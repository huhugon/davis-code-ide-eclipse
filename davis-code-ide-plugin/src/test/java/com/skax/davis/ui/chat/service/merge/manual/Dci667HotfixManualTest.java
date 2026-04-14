package com.skax.davis.ui.chat.service.merge.manual;

import java.util.ArrayList;
import java.util.List;

import com.skax.davis.ui.chat.service.merge.DiffMergeEngine;
import com.skax.davis.ui.chat.service.merge.HunkApplier;
import com.skax.davis.ui.chat.service.merge.MergeResult;
import com.skax.davis.ui.chat.service.merge.MergeStatus;
import com.skax.davis.ui.diff.model.ChangeInfo;
import com.skax.davis.ui.diff.model.ChangeSetInfo;
import com.skax.davis.ui.diff.model.FileDiffInfo;
import com.skax.davis.ui.diff.model.HunkHeaderInfo;
import com.skax.davis.ui.diff.model.HunkInfo;

/**
 * DCI-667 Hot Fix 검증용 standalone main.
 *
 * 실제 사용자 시나리오 재현:
 *   - 원본: HealthController.java (CRLF, sum/ping/multiply 3개 메서드)
 *   - CS1: Sum 주석 영문→한글 (line 13~14)
 *   - CS2: Ping 주석 영문→한글 (line 26~27)
 *   - CS3: Multiply 주석 영문→한글 (line 35~36)
 *   - 모든 ChangeInfo.content는 trailing \r 포함 (Runtime이 CRLF 디프 split할 때 남는 형태)
 *
 * 기대: SUCCESS × 3, 최종 workingBuffer는 3개 메서드 모두 한글화
 *
 * 실행:
 *   javac -cp "lib/jgit.jar" -d /tmp/check ... HunkApplier.java DiffMergeEngine.java ... Dci667HotfixManualTest.java
 *   java -cp "/tmp/check;lib/jgit.jar" com.skax.davis.ui.chat.service.merge.manual.Dci667HotfixManualTest
 */
public class Dci667HotfixManualTest {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        System.out.println("=== DCI-667 Hot Fix Manual Test ===");

        testStripCrSimple();
        testStripTrailingWhitespace();
        testHunkApplyWithCrInContent();
        testRealUserScenarioCrlfWith3Methods();
        testLlmRepeatsSameWorkPreservesMergedState();

        System.out.println();
        System.out.println("=== Summary ===");
        System.out.println("PASSED: " + passed);
        System.out.println("FAILED: " + failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    // ==========================================================================
    // Test 1: stripCr 단순 케이스
    // ==========================================================================

    private static void testStripCrSimple() {
        String original = "foo\r";
        StringBuilder buffer = new StringBuilder();
        buffer.append(original);
        // splitLines는 private이므로 normalizeForCompare로 검증
        String normalized = HunkApplier.normalizeForCompare("foo\r\nbar\r\n");
        assertEquals("test 1 (CRLF strip)", "foo\nbar", normalized);
    }

    // ==========================================================================
    // Test 2: trailing whitespace strip
    // ==========================================================================

    private static void testStripTrailingWhitespace() {
        String result = HunkApplier.normalizeForCompare("foo  \nbar\t\nbaz \t \n");
        assertEquals("test 2 (trailing ws strip)", "foo\nbar\nbaz", result);
    }

    // ==========================================================================
    // Test 3: ChangeInfo.content에 trailing \r 있을 때 hunk 적용
    // ==========================================================================

    private static void testHunkApplyWithCrInContent() {
        StringBuilder buffer = new StringBuilder("public class Foo {\n    void bar() {\n    }\n}");
        HunkInfo hunk = newHunk("h1");
        // ChangeInfo content에 \r 포함 (실제 Runtime이 보내는 형태 시뮬레이션)
        addChange(hunk, "context", 1, 1, "public class Foo {\r");
        addChange(hunk, "delete", 2, null, "    void bar() {\r");
        addChange(hunk, "insert", null, 2, "    void baz() {\r");
        addChange(hunk, "context", 3, 3, "    }\r");
        addChange(hunk, "context", 4, 4, "}\r");

        try {
            HunkApplier.apply("Foo.java", buffer, hunk);
            assertEquals("test 3 (CR in content)",
                "public class Foo {\n    void baz() {\n    }\n}",
                buffer.toString());
        } catch (Exception e) {
            fail("test 3 (CR in content)", "exception: " + e.getMessage());
        }
    }

    // ==========================================================================
    // Test 4: 실제 사용자 시나리오 재현 (CRLF 원본 + CRLF ChangeInfo.content)
    // ==========================================================================

    private static void testRealUserScenarioCrlfWith3Methods() {
        // 원본 HealthController.java (CRLF — 사용자 실제 파일과 동일 구조)
        String CR = "\r\n";
        String original = String.join(CR,
            "package com.skax.davis.pm;",
            "",
            "import org.springframework.web.bind.annotation.GetMapping;",
            "import org.springframework.web.bind.annotation.RestController;",
            "",
            "/**",
            " * 헬스 체크 컨트롤러",
            " */",
            "@RestController",
            "public class HealthController {",
            "    ",
            "    /**",
            "     * Sum numbers from 1 to 300",
            "     * @return Sum from 1 to 300",
            "     */",
            "    @GetMapping(\"/sum\")",
            "    public int sum1To300() {",
            "        int sum = 0;",
            "        for (int i = 1; i <= 300; i++) {",
            "            sum += i;",
            "        }",
            "        return sum;",
            "    }",
            "    ",
            "    /**",
            "     * Ping request handler",
            "     * @return Pong response",
            "     */",
            "    @GetMapping(\"/ping\")",
            "    public String ping() {",
            "        return \"pong\";",
            "    }",
            "    ",
            "    /**",
            "     * Multiply numbers from 1 to 300",
            "     * @return Product from 1 to 300 (BigInteger)",
            "     */",
            "    @GetMapping(\"/multiply\")",
            "    public java.math.BigInteger multiply1To300() {",
            "        java.math.BigInteger product = java.math.BigInteger.ONE;",
            "        for (int i = 1; i <= 300; i++) {",
            "            product = product.multiply(java.math.BigInteger.valueOf(i));",
            "        }",
            "        return product;",
            "    }",
            "}"
        );

        // CS1: Sum 주석 번역 (line 13~14)
        // ChangeInfo.content는 \r 포함 (실제 Runtime 동작 시뮬레이션)
        ChangeSetInfo cs1 = newChangeSet("cs1");
        FileDiffInfo f1 = newFile("f1", "HealthController.java", original);
        cs1.getFiles().add(f1);
        HunkInfo h1 = newHunk("h1");
        addChange(h1, "context", 10, 10, "public class HealthController {\r");
        addChange(h1, "context", 11, 11, "    \r"); // 빈 줄에 trailing space (CRLF로 들어옴)
        addChange(h1, "context", 12, 12, "    /**\r");
        addChange(h1, "delete", 13, null, "     * Sum numbers from 1 to 300\r");
        addChange(h1, "delete", 14, null, "     * @return Sum from 1 to 300\r");
        addChange(h1, "insert", null, 13, "     * 1 부터 300 까지 숫자 합산\r");
        addChange(h1, "insert", null, 14, "     * @return 1 부터 300 까지의 합\r");
        addChange(h1, "context", 15, 15, "     */\r");
        addChange(h1, "context", 16, 16, "    @GetMapping(\"/sum\")\r");
        addChange(h1, "context", 17, 17, "    public int sum1To300() {\r");
        f1.getHunks().add(h1);

        // CS2: Ping 주석 번역 (line 26~27, CS1 적용 후 동일 위치)
        ChangeSetInfo cs2 = newChangeSet("cs2");
        FileDiffInfo f2 = newFile("f1", "HealthController.java", null); // originalCode 미포함
        cs2.getFiles().add(f2);
        HunkInfo h2 = newHunk("h2");
        addChange(h2, "context", 23, 23, "    }\r");
        addChange(h2, "context", 24, 24, "    \r");
        addChange(h2, "context", 25, 25, "    /**\r");
        addChange(h2, "delete", 26, null, "     * Ping request handler\r");
        addChange(h2, "delete", 27, null, "     * @return Pong response\r");
        addChange(h2, "insert", null, 26, "     * 핑 요청 처리\r");
        addChange(h2, "insert", null, 27, "     * @return 퐁 응답\r");
        addChange(h2, "context", 28, 28, "     */\r");
        addChange(h2, "context", 29, 29, "    @GetMapping(\"/ping\")\r");
        addChange(h2, "context", 30, 30, "    public String ping() {\r");
        f2.getHunks().add(h2);

        // CS3: Multiply 주석 번역 (line 35~36)
        ChangeSetInfo cs3 = newChangeSet("cs3");
        FileDiffInfo f3 = newFile("f1", "HealthController.java", null);
        cs3.getFiles().add(f3);
        HunkInfo h3 = newHunk("h3");
        addChange(h3, "context", 32, 32, "    }\r");
        addChange(h3, "context", 33, 33, "    \r");
        addChange(h3, "context", 34, 34, "    /**\r");
        addChange(h3, "delete", 35, null, "     * Multiply numbers from 1 to 300\r");
        addChange(h3, "delete", 36, null, "     * @return Product from 1 to 300 (BigInteger)\r");
        addChange(h3, "insert", null, 35, "     * 1 부터 300 까지 숫자 곱셈\r");
        addChange(h3, "insert", null, 36, "     * @return 1 부터 300 까지의 곱 (BigInteger)\r");
        addChange(h3, "context", 37, 37, "     */\r");
        addChange(h3, "context", 38, 38, "    @GetMapping(\"/multiply\")\r");
        addChange(h3, "context", 39, 39, "    public java.math.BigInteger multiply1To300() {\r");
        f3.getHunks().add(h3);

        // 실행
        DiffMergeEngine engine = new DiffMergeEngine();
        try {
            MergeResult r1 = engine.initialize("cs1", cs1);
            assertStatus("test 4 - CS1", MergeStatus.SUCCESS, r1.getStatus("HealthController.java"));

            MergeResult r2 = engine.applyIncremental("cs1", cs2);
            assertStatus("test 4 - CS2", MergeStatus.SUCCESS, r2.getStatus("HealthController.java"));

            MergeResult r3 = engine.applyIncremental("cs1", cs3);
            assertStatus("test 4 - CS3", MergeStatus.SUCCESS, r3.getStatus("HealthController.java"));

            // 최종 workingBuffer 확인
            String finalBuffer = engine.getWorkingBuffer("cs1", "HealthController.java");
            System.out.println();
            System.out.println("--- Final workingBuffer ---");
            System.out.println(finalBuffer);
            System.out.println("--- end ---");

            assertContains("test 4 - Sum 한글", finalBuffer, "1 부터 300 까지 숫자 합산");
            assertContains("test 4 - Ping 한글", finalBuffer, "핑 요청 처리");
            assertContains("test 4 - Multiply 한글", finalBuffer, "1 부터 300 까지 숫자 곱셈");
            assertNotContains("test 4 - Sum 영문 제거", finalBuffer, "Sum numbers from 1 to 300");
            assertNotContains("test 4 - Ping 영문 제거", finalBuffer, "Ping request handler");
            assertNotContains("test 4 - Multiply 영문 제거", finalBuffer, "Multiply numbers from 1 to 300");

            // regenerateMerged 결과도 검증
            ChangeSetInfo merged = engine.regenerateMerged("cs1");
            FileDiffInfo mf = merged.getFiles().get(0);
            int hunkCount = mf.getHunks().size();
            System.out.println("regenerateMerged hunk count: " + hunkCount);
            // 3개 메서드의 변경 → JGit이 3개의 별도 Edit으로 인식해야 함
            // (JGit이 합치면 1~3개 사이일 수 있지만 최소 1개는 있어야 함)
            assertTrue("test 4 - merged hunks > 0", hunkCount >= 1);
        } catch (Exception e) {
            e.printStackTrace();
            fail("test 4 - real scenario", "exception: " + e.getMessage());
        }
    }

    // ==========================================================================
    // Test 5: LLM이 같은 작업을 반복 전송해도 mergedChangeSet 화면이 망가지지 않음
    //
    // 실제 사용자 로그(2026-04-10 10:19) 재현:
    //   - CS1~CS3: Sum/Ping/Multiply 순차 변환 (모두 SUCCESS, 화면에 3개 hunk)
    //   - CS4: Sum 변환을 또 보냄 (FALLBACK — workingBuffer는 이미 한글)
    //   - 검증 핵심: CS4 FALLBACK 후에도 workingBuffer 변화 없고, regenerateMerged는
    //     여전히 3개 hunk를 반환해야 함 (이게 DiffController FALLBACK fix의 전제)
    // ==========================================================================

    private static void testLlmRepeatsSameWorkPreservesMergedState() {
        String CR = "\r\n";
        String original = String.join(CR,
            "package com.skax.davis.pm;",
            "",
            "/**",
            " * Sum 1 to 10",
            " */",
            "public int sum() {",
            "    return 55;",
            "}",
            "",
            "/**",
            " * Ping handler",
            " */",
            "public String ping() {",
            "    return \"pong\";",
            "}"
        );

        // CS1: Sum 주석을 한글로 (line 4)
        ChangeSetInfo cs1 = newChangeSet("cs1");
        FileDiffInfo f1 = newFile("f1", "Test.java", original);
        cs1.getFiles().add(f1);
        HunkInfo h1 = newHunk("h1");
        addChange(h1, "context", 3, 3, "/**\r");
        addChange(h1, "delete", 4, null, " * Sum 1 to 10\r");
        addChange(h1, "insert", null, 4, " * 1부터 10까지 합산\r");
        addChange(h1, "context", 5, 5, " */\r");
        f1.getHunks().add(h1);

        // CS2: Ping 주석을 한글로 (line 11)
        ChangeSetInfo cs2 = newChangeSet("cs2");
        FileDiffInfo f2 = newFile("f1", "Test.java", null);
        cs2.getFiles().add(f2);
        HunkInfo h2 = newHunk("h2");
        addChange(h2, "context", 10, 10, "/**\r");
        addChange(h2, "delete", 11, null, " * Ping handler\r");
        addChange(h2, "insert", null, 11, " * 핑 핸들러\r");
        addChange(h2, "context", 12, 12, " */\r");
        f2.getHunks().add(h2);

        // CS3: LLM이 Sum 변환을 또 보냄 (이미 한글인데 영문 가정으로)
        ChangeSetInfo cs3DupSum = newChangeSet("cs3");
        FileDiffInfo f3 = newFile("f1", "Test.java", null);
        cs3DupSum.getFiles().add(f3);
        HunkInfo h3 = newHunk("h3-dup");
        addChange(h3, "context", 3, 3, "/**\r");
        addChange(h3, "delete", 4, null, " * Sum 1 to 10\r"); // 이미 한글이라 mismatch 예상
        addChange(h3, "insert", null, 4, " * 1부터 10까지 합산\r");
        addChange(h3, "context", 5, 5, " */\r");
        f3.getHunks().add(h3);

        DiffMergeEngine engine = new DiffMergeEngine();
        try {
            // CS1 적용 → SUCCESS, 1개 hunk
            MergeResult r1 = engine.initialize("cs", cs1);
            assertStatus("test 5 - CS1 SUCCESS", MergeStatus.SUCCESS, r1.getStatus("Test.java"));

            // CS2 적용 → SUCCESS, 누적
            MergeResult r2 = engine.applyIncremental("cs", cs2);
            assertStatus("test 5 - CS2 SUCCESS", MergeStatus.SUCCESS, r2.getStatus("Test.java"));

            // 이 시점 mergedHunks = 2개여야 함 (Sum 한글, Ping 한글)
            ChangeSetInfo mergedBefore = engine.regenerateMerged("cs");
            int hunksBefore = mergedBefore.getFiles().get(0).getHunks().size();
            String bufBefore = engine.getWorkingBuffer("cs", "Test.java");
            assertEquals("test 5 - 2 hunks before duplicate CS",
                "2", String.valueOf(hunksBefore));

            // CS3(중복 Sum) 적용 → FALLBACK 예상
            MergeResult r3 = engine.applyIncremental("cs", cs3DupSum);
            assertStatus("test 5 - CS3 dup FALLBACK", MergeStatus.FALLBACK, r3.getStatus("Test.java"));

            // 핵심 검증 1: workingBuffer 변화 없음 (snapshot 롤백 작동)
            String bufAfter = engine.getWorkingBuffer("cs", "Test.java");
            assertEquals("test 5 - workingBuffer unchanged after FALLBACK", bufBefore, bufAfter);

            // 핵심 검증 2: regenerateMerged 결과도 변화 없음 (FALLBACK 후에도 2개 hunk 유지)
            ChangeSetInfo mergedAfter = engine.regenerateMerged("cs");
            int hunksAfter = mergedAfter.getFiles().get(0).getHunks().size();
            assertEquals("test 5 - regenerateMerged returns same hunks after FALLBACK",
                String.valueOf(hunksBefore), String.valueOf(hunksAfter));

            // 추가: 4번째 CS도 (Ping 중복) 한 번 더 → 또 FALLBACK이지만 여전히 2개 hunk 유지
            ChangeSetInfo cs4DupPing = newChangeSet("cs4");
            FileDiffInfo f4 = newFile("f1", "Test.java", null);
            cs4DupPing.getFiles().add(f4);
            HunkInfo h4 = newHunk("h4-dup");
            addChange(h4, "context", 10, 10, "/**\r");
            addChange(h4, "delete", 11, null, " * Ping handler\r");
            addChange(h4, "insert", null, 11, " * 핑 핸들러\r");
            addChange(h4, "context", 12, 12, " */\r");
            f4.getHunks().add(h4);

            MergeResult r4 = engine.applyIncremental("cs", cs4DupPing);
            assertStatus("test 5 - CS4 dup ping FALLBACK", MergeStatus.FALLBACK, r4.getStatus("Test.java"));

            ChangeSetInfo mergedFinal = engine.regenerateMerged("cs");
            int hunksFinal = mergedFinal.getFiles().get(0).getHunks().size();
            assertEquals("test 5 - 누적 mergedHunks 유지 (LLM 반복 전송 영향 없음)",
                String.valueOf(hunksBefore), String.valueOf(hunksFinal));
        } catch (Exception e) {
            e.printStackTrace();
            fail("test 5 - LLM repeat scenario", "exception: " + e.getMessage());
        }
    }

    // ==========================================================================
    // Helpers
    // ==========================================================================

    private static ChangeSetInfo newChangeSet(String id) {
        ChangeSetInfo cs = new ChangeSetInfo();
        cs.setId(id);
        cs.setFiles(new ArrayList<>());
        return cs;
    }

    private static FileDiffInfo newFile(String id, String path, String originalCode) {
        FileDiffInfo f = new FileDiffInfo();
        f.setId(id);
        f.setPath(path);
        f.setOperation("modify");
        f.setOriginalCode(originalCode);
        f.setHunks(new ArrayList<>());
        return f;
    }

    private static HunkInfo newHunk(String id) {
        HunkInfo h = new HunkInfo();
        h.setId(id);
        h.setStatus("pending");
        h.setHeader(new HunkHeaderInfo());
        h.setChanges(new ArrayList<>());
        return h;
    }

    private static void addChange(HunkInfo hunk, String type, Integer oldLine, Integer newLine, String content) {
        ChangeInfo ci = new ChangeInfo();
        ci.setType(type);
        ci.setOldLineNumber(oldLine);
        ci.setNewLineNumber(newLine);
        ci.setContent(content);
        hunk.getChanges().add(ci);
    }

    // ==========================================================================
    // Assertion helpers
    // ==========================================================================

    private static void assertEquals(String name, String expected, String actual) {
        if (expected.equals(actual)) {
            pass(name);
        } else {
            fail(name, "expected=" + escape(expected) + " actual=" + escape(actual));
        }
    }

    private static void assertStatus(String name, MergeStatus expected, MergeStatus actual) {
        if (expected == actual) {
            pass(name);
        } else {
            fail(name, "expected=" + expected + " actual=" + actual);
        }
    }

    private static void assertContains(String name, String haystack, String needle) {
        if (haystack != null && haystack.contains(needle)) {
            pass(name);
        } else {
            fail(name, "needle not found: " + needle);
        }
    }

    private static void assertNotContains(String name, String haystack, String needle) {
        if (haystack != null && !haystack.contains(needle)) {
            pass(name);
        } else {
            fail(name, "needle should NOT be present: " + needle);
        }
    }

    private static void assertTrue(String name, boolean cond) {
        if (cond) pass(name);
        else fail(name, "condition false");
    }

    private static void pass(String name) {
        System.out.println("[PASS] " + name);
        passed++;
    }

    private static void fail(String name, String detail) {
        System.out.println("[FAIL] " + name + " — " + detail);
        failed++;
    }

    private static String escape(String s) {
        if (s == null) return "<null>";
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\r') sb.append("\\r");
            else if (c == '\n') sb.append("\\n");
            else if (c == '\t') sb.append("\\t");
            else sb.append(c);
        }
        sb.append('"');
        return sb.toString();
    }
}
