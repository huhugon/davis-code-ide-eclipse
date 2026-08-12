#!/usr/bin/env python3
"""OSS-Notices.txt 생성 — Eclipse 플러그인 배포물(jar)에 동봉되는 서드파티 고지문.

원칙: 매니페스트가 아니라 **산출물**이 진실이다.
  대상 = davis-code-ide-plugin/lib/**.jar 중 build.properties 의 bin.includes 가 실제로 담는 것.
  (Bundle-ClassPath 등재 수와 동봉 수가 다르므로 bin.includes 를 기준으로 교차한다.)

라이선스 메타는 jar 안에서 순서대로 찾는다:
  META-INF/LICENSE* · META-INF/NOTICE* · META-INF/maven/**/pom.xml(<licenses>) ·
  about.html(Eclipse 관례) · MANIFEST.MF(Bundle-License)
찾지 못하면 MANUAL 표(아래)를 쓰고, 그것도 없으면 경고 + exit 2 (수동 확인 필요).

사용법:  python3 scripts/gen-oss-notices.py
"""
import argparse
import hashlib
import json
import os
import re
import sys
from pathlib import Path
import zipfile
from collections import OrderedDict

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PLUGIN = os.path.join(ROOT, 'davis-code-ide-plugin')
LIB = os.path.join(PLUGIN, 'lib')
BUILD_PROPS = os.path.join(PLUGIN, 'build.properties')
OUT_FILE = os.path.join(PLUGIN, 'OSS-Notices.txt')

# jar 안에 라이선스 메타가 없는 것 — 근거(출처)를 함께 남긴다. 추측 금지: upstream 원문 확인분만.
MANUAL = {
    'flexmark': dict(
        license='BSD-2-Clause',
        copyright=['Copyright (c) 2015-2016, Atlassian Pty Ltd',
                   'Copyright (c) 2016-2018, Vladimir Schneider'],
        source='upstream LICENSE.txt (vsch/flexmark-java) — jar 내부 미포함, 2026-07-30 확인',
        homepage='https://github.com/vsch/flexmark-java',
    ),
    'annotations': dict(
        license='Apache-2.0',
        copyright=['Copyright 2000-2016 JetBrains s.r.o.'],
        source='upstream LICENSE.txt (JetBrains/java-annotations) — jar 내부 미포함, 2026-07-30 확인',
        homepage='https://github.com/JetBrains/java-annotations',
    ),
    'reactive-streams': dict(
        license='MIT-0',
        copyright=['Copyright 2014 Reactive Streams'],
        source='upstream LICENSE (reactive-streams/reactive-streams-jvm) — jar 내부 미포함, 2026-07-30 확인',
        homepage='https://www.reactive-streams.org/',
    ),
}

# 표기가 제각각인 라이선스 이름을 SPDX 로 정규화한다(요약 집계가 갈라지는 것을 막는다).
SPDX_RULES = [
    (re.compile(r'apache', re.I), 'Apache-2.0'),
    (re.compile(r'epl-?v?1|eclipse public license.*1|epl-1', re.I), 'EPL-1.0'),
    (re.compile(r'epl-?v?2|eclipse public license.*2', re.I), 'EPL-2.0'),
    (re.compile(r'eclipse distribution license|\bedl\b', re.I), 'EDL-1.0 (BSD-3-Clause style)'),
    (re.compile(r'mit no attribution|mit-0', re.I), 'MIT-0'),
    (re.compile(r'\bmit\b|opensource\.org/license/mit', re.I), 'MIT'),
    (re.compile(r'bsd.?2|simplified bsd', re.I), 'BSD-2-Clause'),
    (re.compile(r'bsd.?3', re.I), 'BSD-3-Clause'),
    (re.compile(r'mozilla|\bmpl\b', re.I), 'MPL-2.0'),
    (re.compile(r'lesser general public|\blgpl\b', re.I), 'LGPL-2.1'),
    (re.compile(r'h2database\.com/html/license', re.I), 'MPL-2.0 OR EPL-1.0'),
]


# CycloneDX 의 license.id 는 SPDX 식별자여야 한다. 여기 없는 라벨은 name 으로 넣는다.
SPDX_IDS = {'Apache-2.0', 'LGPL-2.1-or-later', 'EPL-1.0', 'MIT', 'MIT-0',
            'BSD-2-Clause', 'BSD-3-Clause', 'MPL-2.0', 'EDL-1.0'}


def _cdx_licenses(entry):
    """CycloneDX licenses 배열.

    듀얼 라이선스는 **선택한 쪽**을 싣는다 — DC-1258 §3 에서 logback·h2 를 EPL-1.0 으로
    선택 선언했고, 그것이 이 배포물에 실제 적용되는 라이선스다. CycloneDX 에는 '선택'
    개념이 없어 원 듀얼 표기를 그대로 두면 미결정으로 읽힌다(선언은 고지문이 담는다).
    """
    label = DUAL_CHOICE.get(entry['artifact']) or entry.get('license')
    if not label:
        return []
    parts = [p.strip() for p in label.split(' OR ') if p.strip()]
    clean = [p.split('(')[0].strip() for p in parts]
    if len(parts) > 1 and all(c in SPDX_IDS for c in clean):
        return [{'expression': ' OR '.join(clean)}]
    return [{'license': {'id': c} if c in SPDX_IDS else {'name': raw}}
            for raw, c in zip(parts, clean)]


def _purl(info):
    """pkg:maven/<group>/<artifact>@<version>. group 을 못 찾으면 generic 으로 떨어뜨린다."""
    ver = '' if info['version'] == '(unknown)' else f"@{info['version']}"
    if info.get('group'):
        return f"pkg:maven/{info['group']}/{info['artifact']}{ver}"
    return f"pkg:generic/{info['artifact']}{ver}"


def build_sbom(infos, product, source_desc):
    """**폴딩 전 jar 단위**로 CycloneDX 1.6 문서를 만든다.

    고지문은 flexmark 다모듈을 1건으로 접지만 SBOM 은 접지 않는다 — purl 이 artifact 단위
    식별자라 접으면 나머지가 취약점 대조에서 사라진다. 대상 집합은 두 산출물이 같다.

    timestamp·serialNumber 는 넣지 않는다(CycloneDX 선택 필드). 넣으면 같은 입력에서
    매번 다른 파일이 나와 CI 의 커밋본 대조 게이트가 성립하지 않는다.
    """
    components = []
    for i in infos:
        c = {'type': 'library', 'name': i['artifact'], 'version': i['version'],
             'purl': _purl(i)}
        lic = _cdx_licenses(i)
        if lic:
            c['licenses'] = lic
        if i.get('sha1'):
            c['hashes'] = [{'alg': 'SHA-1', 'content': i['sha1']}]
        if i.get('homepage'):
            c['externalReferences'] = [{'type': 'website', 'url': i['homepage']}]
        components.append(c)
    return {
        'bomFormat': 'CycloneDX',
        'specVersion': '1.6',
        'version': 1,
        'metadata': {
            'tools': {'components': [{'type': 'application', 'name': 'gen-oss-notices.py'}]},
            'component': {'type': 'application', 'name': product},
            'properties': [{'name': 'davis:source', 'value': source_desc}],
        },
        'components': components,
    }


LICENSE_TEXT_DIR = Path(__file__).resolve().parent / 'license-texts'


def _load_standard_texts() -> dict:
    """SPDX 공식 라이선스 원문. 파일이 없으면 빈 dict — 생성은 계속된다."""
    out = {}
    if not LICENSE_TEXT_DIR.is_dir():
        return out
    for f in sorted(LICENSE_TEXT_DIR.glob('*.txt')):
        try:
            out[f.stem] = f.read_text(encoding='utf-8').strip()
        except OSError:
            pass
    return out


def normalize_license(raw):
    """원문 표기를 SPDX 로 바꾼다. 복수 라이선스(OR)는 각각 정규화해 합친다."""
    if not raw:
        return None
    parts = re.split(r'\s+OR\s+|\s*,\s*(?=http)', raw)
    out = []
    for p in parts:
        hit = next((spdx for rx, spdx in SPDX_RULES if rx.search(p)), None)
        for token in (hit.split(' OR ') if hit else [p.strip()[:60]]):
            if token and token not in out:
                out.append(token)
    return ' OR '.join(out) if out else raw.strip()[:60]

# 듀얼 라이선스는 "선택" 을 선언해야 효력이 있다 (DC-1258 §3).
DUAL_CHOICE = {
    'logback-core': 'EPL-1.0',
    'logback-classic': 'EPL-1.0',
    'h2-mvstore': 'EPL-1.0',
}

# flexmark 다모듈 = 고지 1건으로 묶는다 (DC-1258: 38 jar → 14 항목).
GROUPS = [('flexmark', re.compile(r'^flexmark'))]


def shipped_jars():
    """build.properties bin.includes 가 담는 jar 만 대상으로 한다."""
    with open(BUILD_PROPS, encoding='utf-8') as f:
        raw = f.read()
    m = re.search(r'bin\.includes\s*=\s*(.*?)(?:\n[a-z]|\Z)', raw, re.S)
    entries = []
    if m:
        # `값,\` + 개행 + 들여쓰기 형식 — 역슬래시·공백·개행을 모두 제거해야 경로만 남는다
        entries = [re.sub(r'[\\\s]', '', e) for e in m.group(1).split(',')]
        entries = [e for e in entries if e]
    inc_jars, inc_dirs = set(), set()
    for e in entries:
        if e.endswith('.jar'):
            inc_jars.add(e)
        elif e.endswith('/'):
            inc_dirs.add(e)

    found, missing = [], []
    for j in inc_jars:
        p = os.path.join(PLUGIN, j)
        (found if os.path.isfile(p) else missing).append(j)
    for d in inc_dirs:
        base = os.path.join(PLUGIN, d)
        if not os.path.isdir(base):
            continue
        for dirpath, _, files in os.walk(base):
            for fn in sorted(files):
                if fn.endswith('.jar'):
                    found.append(os.path.relpath(os.path.join(dirpath, fn), PLUGIN))
    # lib 안에 있지만 bin.includes 에 없는 jar = 배포되지 않음 → 고지 대상 아님
    on_disk = set()
    for dirpath, _, files in os.walk(LIB):
        for fn in files:
            if fn.endswith('.jar'):
                on_disk.add(os.path.relpath(os.path.join(dirpath, fn), PLUGIN))
    not_shipped = sorted(on_disk - set(found))
    return sorted(set(found)), missing, not_shipped


def artifact_of(jar_rel):
    name = os.path.basename(jar_rel)[:-4]
    m = re.match(r'^(.*?)-(\d[\w.\-]*)$', name)
    return (m.group(1), m.group(2)) if m else (name, '(unknown)')


def read_zip_text(z, names, limit=200000):
    for n in names:
        try:
            return z.read(n).decode('utf-8', 'replace')[:limit]
        except KeyError:
            continue
    return None


def licenses_from_pom(pom_xml):
    out = []
    for blk in re.findall(r'<license>(.*?)</license>', pom_xml or '', re.S):
        nm = re.search(r'<name>(.*?)</name>', blk, re.S)
        if nm:
            out.append(re.sub(r'\s+', ' ', nm.group(1)).strip())
    return out


def probe(jar_rel):
    """jar 하나에서 고지에 필요한 정보를 뽑는다."""
    art, ver = artifact_of(jar_rel)
    jar_path = os.path.join(PLUGIN, jar_rel)
    info = dict(artifact=art, version=ver, jar=os.path.basename(jar_rel),
                license=None, copyright=[], notice=None, license_text=None,
                source=None, homepage=None,
                # SBOM 전용 — 고지문은 안 쓴다. hash 는 동봉되는 jar 그 자체의 것이다.
                group=None, sha1=hashlib.sha1(open(jar_path, 'rb').read()).hexdigest())
    with zipfile.ZipFile(jar_path) as z:
        names = z.namelist()

        lic_names = [n for n in names if re.match(r'META-INF/LICENSE(\.txt|\.md)?$', n, re.I)]
        info['license_text'] = read_zip_text(z, lic_names)
        if info['license_text']:
            info['source'] = lic_names[0]

        not_names = [n for n in names if re.match(r'META-INF/NOTICE(\.txt|\.md)?$', n, re.I)]
        info['notice'] = read_zip_text(z, not_names, 20000)

        poms = [n for n in names if re.match(r'META-INF/maven/.*/pom\.xml$', n)]
        if poms:
            # purl 의 maven namespace. pom 본문의 <groupId> 는 부모 POM 에만 있는 경우가
            # 있어 비는 반면, 경로는 항상 group 을 담고 있다.
            g = re.match(r'META-INF/maven/([^/]+)/', poms[0])
            if g:
                info['group'] = g.group(1)
        pom = read_zip_text(z, poms)
        if pom:
            lic = licenses_from_pom(pom)
            if lic:
                info['license'] = ' OR '.join(lic)
                info['source'] = info['source'] or poms[0]
            url = re.search(r'<url>(.*?)</url>', pom, re.S)
            if url:
                info['homepage'] = url.group(1).strip()

        about = read_zip_text(z, ['about.html'], 40000)
        if about and not info['license']:
            txt = re.sub(r'<[^>]+>', ' ', about)
            if re.search(r'Eclipse Distribution License', txt, re.I):
                info['license'] = 'EDL-1.0 (BSD-3-Clause style)'
            elif re.search(r'Eclipse Public License', txt, re.I):
                info['license'] = 'EPL'
            info['source'] = info['source'] or 'about.html'

        mf = read_zip_text(z, ['META-INF/MANIFEST.MF'], 40000)
        if mf:
            # MANIFEST 는 72바이트에서 접히고 다음 줄이 공백 1칸으로 시작한다 — 먼저 펼쳐야
            # Bundle-License 의 URL 이 중간에서 잘리지 않는다(logback 사례).
            mf = re.sub(r'\r?\n ', '', mf)
        if mf and not info['license']:
            bl = re.search(r'Bundle-License:\s*(.+)', mf)
            if bl:
                info['license'] = re.sub(r'\s+', ' ', bl.group(1)).strip()[:120]
                info['source'] = info['source'] or 'MANIFEST.MF Bundle-License'

        # 저작권 고지: LICENSE/NOTICE/about.html 순으로 Copyright 줄 수집
        for blob in (info['license_text'], info['notice'],
                     re.sub(r'<[^>]+>', ' ', about) if about else None):
            if not blob:
                continue
            for line in blob.splitlines():
                t = line.strip()
                if re.match(r'^(copyright|\(c\)|©)', t, re.I) and len(t) < 200:
                    if t not in info['copyright']:
                        info['copyright'].append(t)
                if len(info['copyright']) >= 3:
                    break
            if info['copyright']:
                break

    info['license'] = normalize_license(info['license'])

    man = MANUAL.get(art)
    if man:
        info['license'] = info['license'] or man['license']
        info['homepage'] = info['homepage'] or man.get('homepage')
        info['source'] = info['source'] or man.get('source')
        if not info['copyright'] and man.get('copyright'):
            info['copyright'] = list(man['copyright'])
    return info


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--sbom', default=None,
                    help='CycloneDX SBOM 출력 경로 (예: davis-code-ide-plugin/OSS-SBOM.cdx.json)')
    args = ap.parse_args()

    jars, missing, not_shipped = shipped_jars()
    if missing:
        print(f'경고: bin.includes 에 있으나 파일이 없는 jar {len(missing)}개 — {", ".join(missing)}',
              file=sys.stderr)
    if not_shipped:
        print(f'정보: lib 에 있으나 bin.includes 에 없어 배포되지 않는 jar {len(not_shipped)}개 '
              f'(고지 대상 아님) — {", ".join(os.path.basename(j) for j in not_shipped)}')

    infos = [probe(j) for j in jars]

    # 그룹 병합 (flexmark 다모듈 → 1건)
    entries, grouped = [], OrderedDict()
    for i in infos:
        g = next((gn for gn, pat in GROUPS if pat.match(i['artifact'])), None)
        if g:
            grouped.setdefault(g, []).append(i)
        else:
            entries.append(i)
    for g, members in grouped.items():
        head = dict(members[0])
        head['artifact'] = g
        head['modules'] = sorted(m['artifact'] for m in members)
        head['license'] = head['license'] or next((m['license'] for m in members if m['license']), None)
        head['license_text'] = head['license_text'] or next(
            (m['license_text'] for m in members if m['license_text']), None)
        if not head['copyright']:
            head['copyright'] = next((m['copyright'] for m in members if m['copyright']), [])
        entries.append(head)
        # SBOM 은 폴딩 전 jar 단위로 내므로 그룹에서 확정된 라이선스를 멤버에게 되돌린다.
        # 같은 프로젝트의 다모듈이라 라이선스가 같다. 안 하면 SBOM 에서 flexmark 모듈들이
        # 라이선스 미상이 된다(개별 jar 에는 메타가 없고 upstream LICENSE 가 전체에 걸린다).
        for m in members:
            m['license'] = m['license'] or head['license']
    entries.sort(key=lambda x: x['artifact'].lower())

    # jar 에 전문이 없는 구성요소는 **SPDX 공식 원문**으로 채운다(scripts/license-texts/).
    # 전에는 "전문은 각 라이선스의 공식 원문을 따른다"고 적고 넘어갔는데, MIT·BSD 계열은
    # **전문 재현 자체가 라이선스 조건**이라 그 문장만으로는 충족되지 않는다.
    # 원문을 리포에 두는 이유 = 에어갭 빌드에서 네트워크 없이 생성돼야 하기 때문.
    std = _load_standard_texts()
    for e in entries:
        if e['license_text']:
            continue
        # 라벨에 부연이 붙는다: 'EDL-1.0 (BSD-3-Clause style)' → 'EDL-1.0'
        key = (DUAL_CHOICE.get(e['artifact']) or e['license'] or '').split('(')[0].strip()
        txt = std.get(key)
        if txt:
            e['license_text'] = txt
            e['license_text_source'] = 'SPDX'

    undetermined = [e for e in entries if not e['license']]
    no_text = [e for e in entries if not e['license_text']]

    L = []
    L.append('<Third Party Open Source Software Notices>')
    L.append('')
    L.append('This product includes third-party open source software components.')
    L.append('The following notices are provided in accordance with the applicable open source licenses.')
    L.append('')
    L.append('AXgenticWire-SW Eng (AXGentic Code) — Eclipse Plug-in')
    L.append(f'Components: {len(entries)}  (shipped jars: {len(jars)})')
    L.append('')
    L.append('본 목록은 배포물에 실제 동봉되는 jar(build.properties 의 bin.includes 기준)만을 대상으로 하며,')
    L.append('각 jar 내부의 라이선스 메타데이터(META-INF/LICENSE·NOTICE·maven pom.xml·about.html·MANIFEST)에서')
    L.append('기계적으로 추출한 것이다. flexmark 다모듈은 하나의 구성요소로 묶어 표기한다.')
    L.append('')

    bylic = OrderedDict()
    for e in entries:
        bylic.setdefault(e['license'] or '(UNDETERMINED)', []).append(e)

    L.append('=' * 78)
    L.append('1. Summary by License')
    L.append('=' * 78)
    L.append('')
    for lic, lst in sorted(bylic.items()):
        L.append(f'{lic}  ({len(lst)})')
        L.append('    ' + ', '.join(e['artifact'] for e in lst))
        L.append('')

    dual = [e for e in entries if e['artifact'] in DUAL_CHOICE]
    if dual:
        L.append('=' * 78)
        L.append('2. Dual-licensed Components — License Selection')
        L.append('=' * 78)
        L.append('')
        L.append('아래 구성요소는 복수 라이선스 중 택일이 가능하며, 본 제품은 다음을 선택한다.')
        L.append('')
        for e in dual:
            L.append(f"  {e['artifact']} {e['version']} : {e['license']}  ->  선택 = {DUAL_CHOICE[e['artifact']]}")
        L.append('')

    L.append('=' * 78)
    L.append('3. Components')
    L.append('=' * 78)
    L.append('')
    for idx, e in enumerate(entries, 1):
        L.append(f"{idx}. {e['artifact']}")
        L.append(f"Version : {e['version']}")
        lic = e['license'] or '(UNDETERMINED — 수동 확인 필요)'
        if e['artifact'] in DUAL_CHOICE:
            lic += f" (선택: {DUAL_CHOICE[e['artifact']]})"
        L.append(f"License : {lic}")
        for c in (e['copyright'] or ['Copyright (c) — see license text below']):
            L.append(c)
        if e.get('homepage'):
            L.append(f"Homepage: {e['homepage']}")
        if e.get('modules'):
            L.append(f"Modules : {', '.join(e['modules'])}")
        else:
            L.append(f"Jar     : {e['jar']}")
        if e.get('source'):
            L.append(f"Source  : {e['source']}")
        if e.get('notice'):
            L.append('-- NOTICE (Apache-2.0 요구) --')
            L.append(e['notice'].strip())
        L.append('')

    L.append('=' * 78)
    L.append('4. Full License Texts')
    L.append('=' * 78)
    L.append('')
    seen = set()
    for e in entries:
        if not e['license_text']:
            continue
        key = (e['license'], e['license_text'][:400])
        if key in seen:
            continue
        seen.add(key)
        L.append('-' * 78)
        src = 'SPDX official text' if e.get('license_text_source') == 'SPDX' else f"as distributed with {e['artifact']}"
        L.append(f"{e['license'] or '(UNDETERMINED)'} — {src}")
        L.append('-' * 78)
        L.append(e['license_text'].strip())
        L.append('')

    if no_text:
        L.append('-' * 78)
        L.append('아래 구성요소는 jar 내부에 라이선스 전문이 동봉되어 있지 않다.')
        L.append('라이선스 종류·저작권자는 위 3항에 기재했으며, 전문은 각 라이선스의 공식 원문을 따른다.')
        L.append('-' * 78)
        for e in no_text:
            L.append(f"  {e['artifact']} {e['version']} : {e['license'] or '(UNDETERMINED)'}")
        L.append('')

    with open(OUT_FILE, 'w', encoding='utf-8') as f:
        f.write('\n'.join(L) + '\n')

    if args.sbom:
        sbom = build_sbom(infos, 'davis-code-eclipse', f'bin.includes shipped jars ({len(jars)})')
        with open(args.sbom, 'w', encoding='utf-8') as f:
            json.dump(sbom, f, ensure_ascii=False, indent=2)
            f.write('\n')
        print(f'{os.path.basename(args.sbom)} 생성: {len(sbom["components"])} components '
              f'(CycloneDX 1.6 — 폴딩 전 jar 단위)')

    print(f'OSS-Notices.txt 생성: {len(entries)} components / shipped jars {len(jars)}')
    print(f'  라이선스 전문 미동봉: {len(no_text)}건 — {", ".join(e["artifact"] for e in no_text) or "없음"}')
    if undetermined:
        print('라이선스 판정 실패 — 수동 확인 필요: '
              + ', '.join(f"{e['artifact']} ({e['jar']})" for e in undetermined), file=sys.stderr)
        return 2
    return 0


if __name__ == '__main__':
    sys.exit(main())
