package com.skax.davis.ui.chat.session;

import java.io.File;
import java.util.List;

import org.dizitart.no2.Nitrite;
import org.dizitart.no2.NitriteBuilder;
import org.dizitart.no2.collection.Document;
import org.dizitart.no2.collection.NitriteCollection;
import org.dizitart.no2.filters.Filter;
import org.dizitart.no2.index.IndexOptions;
import org.dizitart.no2.index.IndexType;
import org.dizitart.no2.mvstore.MVStoreModule;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Nitrite Database 사용 예제
 *
 * Nitrite는 경량 임베디드 NoSQL 데이터베이스로 다음과 같은 특징이 있습니다:
 * - 파일 기반 또는 인메모리 데이터베이스
 * - 스키마가 없는 Document 저장
 * - 인덱싱 및 쿼리 지원
 * - ACID 트랜잭션 지원
 */
public class NitriteStorageExample {

    private static final Logger logger = LoggerFactory.getLogger(NitriteStorageExample.class);

    private Nitrite db;
    private NitriteCollection collection;
    private String dbFilePath;

    /**
     * 파일 기반 데이터베이스 생성
     *
     * @param dbFilePath 데이터베이스 파일 경로
     * @param username 사용자명 (암호화 옵션)
     * @param password 비밀번호 (암호화 옵션)
     */
    public NitriteStorageExample(String dbFilePath, String username, String password) {
        this.dbFilePath = dbFilePath;
        openDatabase(username, password);
    }

    /**
     * 인메모리 데이터베이스 생성
     */
    public NitriteStorageExample() {
        this.dbFilePath = null;
        openInMemoryDatabase();
    }

    /**
     * 파일 기반 데이터베이스 열기
     */
    private void openDatabase(String username, String password) {
        try {
            // 디렉토리가 존재하지 않으면 생성
            File dbFile = new File(dbFilePath);
            File parentDir = dbFile.getParentFile();
            if (parentDir != null && !parentDir.exists()) {
                if (parentDir.mkdirs()) {
                    logger.debug("Created directory: {}", parentDir.getAbsolutePath());
                } else {
                    logger.warn("Failed to create directory: {}", parentDir.getAbsolutePath());
                }
            }

            // MVStore 모듈 설정
            MVStoreModule storeModule = MVStoreModule.withConfig()
                    .filePath(dbFilePath)
                    .compress(true)  // 압축 활성화
                    .autoCommitBufferSize(2048)  // 자동 커밋 버퍼 크기
                    .build();

            // Nitrite 데이터베이스 빌더
            NitriteBuilder builder = Nitrite.builder()
                    .loadModule(storeModule);

            // 암호화가 필요한 경우
            if (username != null && password != null) {
                db = builder.openOrCreate(username, password);
            } else {
                db = builder.openOrCreate();
            }

            logger.debug("Nitrite database opened: {}", dbFilePath);

        } catch (Exception e) {
            logger.error("Failed to open Nitrite database", e);
            throw new RuntimeException("Failed to open Nitrite database", e);
        }
    }

    /**
     * 인메모리 데이터베이스 열기
     */
    private void openInMemoryDatabase() {
        try {
            db = Nitrite.builder()
                    .openOrCreate();

            logger.debug("In-memory Nitrite database created");

        } catch (Exception e) {
            logger.error("Failed to create in-memory Nitrite database", e);
            throw new RuntimeException("Failed to create in-memory database", e);
        }
    }

    /**
     * 컬렉션 가져오기 또는 생성
     *
     * @param collectionName 컬렉션 이름
     */
    public void useCollection(String collectionName) {
        if (db == null) {
            throw new IllegalStateException("Database is not opened");
        }
        collection = db.getCollection(collectionName);
        logger.debug("Using collection: {}", collectionName);
    }

    /**
     * Document 삽입
     *
     * @param key 문서 키
     * @param value 문서 값
     */
    public void insert(String key, Object value) {
        if (collection == null) {
            throw new IllegalStateException("Collection is not initialized");
        }

        Document doc = Document.createDocument(key, value);
        collection.insert(doc);
        logger.debug("Document inserted: key={}", key);
    }

    /**
     * 여러 필드를 가진 Document 삽입
     *
     * @param doc Document 객체
     */
    public void insertDocument(Document doc) {
        if (collection == null) {
            throw new IllegalStateException("Collection is not initialized");
        }

        collection.insert(doc);
        logger.debug("Document inserted");
    }

    /**
     * Document 조회
     *
     * @param filter 필터 조건
     * @return 조회된 Document 리스트
     */
    public List<Document> find(Filter filter) {
        if (collection == null) {
            throw new IllegalStateException("Collection is not initialized");
        }

        return collection.find(filter).toList();
    }

    /**
     * 모든 Document 조회
     *
     * @return 모든 Document 리스트
     */
    public List<Document> findAll() {
        if (collection == null) {
            throw new IllegalStateException("Collection is not initialized");
        }

        return collection.find().toList();
    }

    /**
     * Document 업데이트
     *
     * @param filter 업데이트할 문서를 찾는 필터
     * @param update 업데이트할 내용
     */
    public void update(Filter filter, Document update) {
        if (collection == null) {
            throw new IllegalStateException("Collection is not initialized");
        }

        collection.update(filter, update);
        logger.debug("Document updated");
    }

    /**
     * Document 삭제
     *
     * @param filter 삭제할 문서를 찾는 필터
     */
    public void remove(Filter filter) {
        if (collection == null) {
            throw new IllegalStateException("Collection is not initialized");
        }

        collection.remove(filter);
        logger.debug("Document removed");
    }

    /**
     * 컬렉션의 모든 Document 삭제
     */
    public void removeAll() {
        if (collection == null) {
            throw new IllegalStateException("Collection is not initialized");
        }

        collection.remove(Filter.ALL);
        logger.debug("All documents removed");
    }

    /**
     * 인덱스 생성 (이미 존재하면 스킵)
     * 기본적으로 NON-UNIQUE 인덱스를 생성합니다.
     *
     * @param fieldName 인덱스를 생성할 필드명
     */
    public void createIndex(String fieldName) {
        createIndex(fieldName, false);
    }

    /**
     * 인덱스 생성 (unique 옵션 지정 가능)
     *
     * @param fieldName 인덱스를 생성할 필드명
     * @param unique unique 인덱스 여부
     */
    public void createIndex(String fieldName, boolean unique) {
        if (collection == null) {
            throw new IllegalStateException("Collection is not initialized");
        }

        // 인덱스가 이미 존재하는지 확인
        if (!collection.hasIndex(fieldName)) {
            // IndexOptions 설정
            IndexOptions indexOptions = IndexOptions.indexOptions(
                unique ? IndexType.UNIQUE : IndexType.NON_UNIQUE
            );

            collection.createIndex(indexOptions, fieldName);
            logger.debug("Index created on field: {} (unique: {})", fieldName, unique);
        } else {
            logger.debug("Index already exists on field: {}", fieldName);
        }
    }

    /**
     * 컬렉션 삭제
     */
    public void dropCollection() {
        if (collection == null) {
            throw new IllegalStateException("Collection is not initialized");
        }

        String collectionName = collection.getName();
        collection.drop();
        collection = null;
        logger.debug("Collection dropped: {}", collectionName);
    }

    /**
     * 데이터베이스 닫기
     */
    public void close() {
        if (db != null && !db.isClosed()) {
            db.close();
            logger.debug("Nitrite database closed");
        }
    }

    /**
     * 데이터베이스 커밋 (변경사항 강제 저장)
     */
    public void commit() {
        if (db != null && !db.isClosed()) {
            db.commit();
            logger.debug("Database committed");
        }
    }

    /**
     * 데이터베이스 파일 경로 가져오기
     */
    public String getDbFilePath() {
        return dbFilePath;
    }

    /**
     * 데이터베이스가 닫혔는지 확인
     */
    public boolean isClosed() {
        return db == null || db.isClosed();
    }

    /**
     * 데이터베이스 파일 삭제 (닫힌 상태에서만 가능)
     */
    public void deleteDatabase() {
        if (dbFilePath == null) {
            logger.warn("Cannot delete in-memory database");
            return;
        }

        if (!isClosed()) {
            close();
        }

        File dbFile = new File(dbFilePath);
        if (dbFile.exists()) {
            if (dbFile.delete()) {
                logger.debug("Database file deleted: {}", dbFilePath);
            } else {
                logger.error("Failed to delete database file: {}", dbFilePath);
            }
        }
    }
}
