package com.skax.davis.ui.chat.session;

import static org.dizitart.no2.filters.FluentFilter.where;

import java.io.File;
import java.util.List;

import org.dizitart.no2.collection.Document;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Nitrite Database 실제 사용 예제들
 *
 * 이 클래스는 Nitrite Database를 다양한 시나리오에서 어떻게 사용하는지 보여줍니다.
 */
public class NitriteUsageExamples {

    private static final Logger logger = LoggerFactory.getLogger(NitriteUsageExamples.class);

    /**
     * 예제 1: 기본 CRUD 작업
     */
    public static void example1_BasicCRUD() {
        logger.debug("=== Example 1: Basic CRUD Operations ===");

        // 인메모리 데이터베이스 생성
        NitriteStorageExample storage = new NitriteStorageExample();
        storage.useCollection("users");

        // CREATE: Document 삽입
        Document user1 = Document.createDocument("name", "John Doe")
                .put("age", 30)
                .put("email", "john@example.com")
                .put("active", true);
        storage.insertDocument(user1);

        Document user2 = Document.createDocument("name", "Jane Smith")
                .put("age", 25)
                .put("email", "jane@example.com")
                .put("active", true);
        storage.insertDocument(user2);

        // READ: 모든 문서 조회
        logger.debug("All users:");
        List<Document> allUsers = storage.findAll();
        allUsers.forEach(doc -> logger.debug("  - {}", doc));

        // UPDATE: 특정 사용자 업데이트
        Document updateDoc = Document.createDocument("age", 31);
        storage.update(where("name").eq("John Doe"), updateDoc);
        logger.debug("Updated John's age to 31");

        // READ: 업데이트 확인
        List<Document> johns = storage.find(where("name").eq("John Doe"));
        logger.debug("John after update: {}", johns.get(0));

        // DELETE: 특정 사용자 삭제
        storage.remove(where("name").eq("Jane Smith"));
        logger.debug("Deleted Jane Smith");

        // READ: 삭제 확인
        logger.debug("Remaining users: {}", storage.findAll().size());

        storage.close();
    }

    /**
     * 예제 2: 복잡한 쿼리 사용
     */
    public static void example2_ComplexQueries() {
        logger.debug("=== Example 2: Complex Queries ===");

        NitriteStorageExample storage = new NitriteStorageExample();
        storage.useCollection("products");

        // 인덱스 생성 (데이터 삽입 전에 생성해야 함)
        storage.createIndex("category");
        storage.createIndex("price");

        // 상품 데이터 삽입
        storage.insertDocument(Document.createDocument("name", "Laptop")
                .put("category", "Electronics")
                .put("price", 1200.00)
                .put("stock", 50));

        storage.insertDocument(Document.createDocument("name", "Mouse")
                .put("category", "Electronics")
                .put("price", 25.99)
                .put("stock", 200));

        storage.insertDocument(Document.createDocument("name", "Desk")
                .put("category", "Furniture")
                .put("price", 350.00)
                .put("stock", 30));

        // 쿼리 1: 특정 카테고리 조회
        logger.debug("Electronics products:");
        List<Document> electronics = storage.find(where("category").eq("Electronics"));
        electronics.forEach(doc -> logger.debug("  - {}: ${}", doc.get("name"), doc.get("price")));

        // 쿼리 2: 가격 범위 조회
        logger.debug("Products under $100:");
        List<Document> affordable = storage.find(
                where("price").lt(100.0)
        );
        affordable.forEach(doc -> logger.debug("  - {}: ${}", doc.get("name"), doc.get("price")));

        // 쿼리 3: AND 조건
        logger.debug("Electronics under $50:");
        List<Document> cheapElectronics = storage.find(
                where("category").eq("Electronics")
                .and(where("price").lt(50.0))
        );
        cheapElectronics.forEach(doc -> logger.debug("  - {}: ${}", doc.get("name"), doc.get("price")));

        // 쿼리 4: OR 조건
        logger.debug("Either expensive (>$1000) or low stock (<50):");
        List<Document> special = storage.find(
                where("price").gt(1000.0)
                .or(where("stock").lt(50))
        );
        special.forEach(doc -> logger.debug("  - {}: ${} (stock: {})",
                doc.get("name"), doc.get("price"), doc.get("stock")));

        storage.close();
    }

    /**
     * 예제 3: 채팅 히스토리 저장 (실제 사용 케이스)
     */
    public static void example3_ChatHistory() {
        logger.debug("=== Example 3: Chat History Storage ===");

        String dbPath = System.getProperty("user.home") + "/.davis-code/chat-history-example.db";

        // 이전 예제 DB 파일 삭제 (깨끗한 시작)
        deleteDbFileIfExists(dbPath);

        NitriteStorageExample storage = new NitriteStorageExample(dbPath, null, null);
        storage.useCollection("chat_messages");

        // 인덱스 생성 (데이터 삽입 전)
        storage.createIndex("sessionId");
        storage.createIndex("timestamp");

        // 채팅 메시지 저장
        String sessionId = "session-123";
        long timestamp = System.currentTimeMillis();

        storage.insertDocument(Document.createDocument("sessionId", sessionId)
                .put("timestamp", timestamp)
                .put("role", "user")
                .put("message", "How do I create a Java class?"));

        storage.insertDocument(Document.createDocument("sessionId", sessionId)
                .put("timestamp", timestamp + 1000)
                .put("role", "assistant")
                .put("message", "To create a Java class, use the 'class' keyword..."));

        storage.insertDocument(Document.createDocument("sessionId", sessionId)
                .put("timestamp", timestamp + 2000)
                .put("role", "user")
                .put("message", "Can you show me an example?"));

        // 특정 세션의 모든 메시지 조회 (시간순 정렬)
        logger.debug("Messages for session {}:", sessionId);
        List<Document> messages = storage.find(where("sessionId").eq(sessionId));

        // 시간순으로 정렬 (새 리스트로 복사 - Nitrite는 불변 리스트 반환)
        List<Document> sortedMessages = new java.util.ArrayList<>(messages);
        sortedMessages.sort((a, b) -> {
            long timeA = (Long) a.get("timestamp");
            long timeB = (Long) b.get("timestamp");
            return Long.compare(timeA, timeB);
        });

        sortedMessages.forEach(doc -> {
            logger.debug("  [{}] {}: {}",
                    doc.get("timestamp"),
                    doc.get("role"),
                    doc.get("message"));
        });

        // 세션의 메시지 개수 확인
        logger.debug("Total messages in session: {}", sortedMessages.size());

        storage.close();
    }

    /**
     * 예제 4: 파일 기반 데이터베이스 with 암호화
     */
    public static void example4_EncryptedDatabase() {
        logger.debug("=== Example 4: Encrypted Database ===");

        String dbPath = System.getProperty("user.home") + "/.davis-code/secure-data-example.db";
        String username = "admin";
        String password = "securePassword123";

        // 이전 예제 DB 파일 삭제 (깨끗한 시작)
        deleteDbFileIfExists(dbPath);

        // 암호화된 데이터베이스 생성
        NitriteStorageExample storage = new NitriteStorageExample(dbPath, username, password);
        storage.useCollection("sensitive_data");

        // 민감한 데이터 저장
        storage.insertDocument(Document.createDocument("type", "api_key")
                .put("service", "OpenAI")
                .put("key", "sk-xxxxxxxxxxxxx")
                .put("createdAt", System.currentTimeMillis()));

        storage.insertDocument(Document.createDocument("type", "credential")
                .put("service", "GitHub")
                .put("token", "ghp_xxxxxxxxxxxxx")
                .put("createdAt", System.currentTimeMillis()));

        logger.debug("Sensitive data stored securely");

        // 데이터 조회
        List<Document> apiKeys = storage.find(where("type").eq("api_key"));
        logger.debug("Found {} API keys", apiKeys.size());

        storage.close();

        logger.debug("Database closed. Data is encrypted on disk.");
    }

    /**
     * 예제 5: 트랜잭션 및 커밋
     */
    public static void example5_Transactions() {
        logger.debug("=== Example 5: Transactions and Commit ===");

        String dbPath = System.getProperty("user.home") + "/.davis-code/transaction-test-example.db";

        // 이전 예제 DB 파일 삭제 (깨끗한 시작)
        deleteDbFileIfExists(dbPath);

        NitriteStorageExample storage = new NitriteStorageExample(dbPath, null, null);
        storage.useCollection("accounts");

        // 계좌 생성
        storage.insertDocument(Document.createDocument("accountId", "ACC001")
                .put("owner", "Alice")
                .put("balance", 1000.0));

        storage.insertDocument(Document.createDocument("accountId", "ACC002")
                .put("owner", "Bob")
                .put("balance", 500.0));

        logger.debug("Initial balances:");
        storage.findAll().forEach(doc ->
            logger.debug("  {} ({}): ${}", doc.get("accountId"), doc.get("owner"), doc.get("balance")));

        // 송금 시뮬레이션 (Alice -> Bob: $200)
        try {
            // Alice 잔액 감소
            List<Document> aliceAccounts = storage.find(where("accountId").eq("ACC001"));
            if (!aliceAccounts.isEmpty()) {
                Document alice = aliceAccounts.get(0);
                double newBalance = (Double) alice.get("balance") - 200.0;
                storage.update(where("accountId").eq("ACC001"),
                        Document.createDocument("balance", newBalance));
            }

            // Bob 잔액 증가
            List<Document> bobAccounts = storage.find(where("accountId").eq("ACC002"));
            if (!bobAccounts.isEmpty()) {
                Document bob = bobAccounts.get(0);
                double newBalance = (Double) bob.get("balance") + 200.0;
                storage.update(where("accountId").eq("ACC002"),
                        Document.createDocument("balance", newBalance));
            }

            // 변경사항 커밋
            storage.commit();
            logger.debug("Transaction committed successfully");

        } catch (Exception e) {
            logger.error("Transaction failed", e);
        }

        logger.debug("Final balances:");
        storage.findAll().forEach(doc ->
            logger.debug("  {} ({}): ${}", doc.get("accountId"), doc.get("owner"), doc.get("balance")));

        storage.close();
    }

    /**
     * 모든 예제 실행
     */
    public static void runAllExamples() {
        try {
            example1_BasicCRUD();
            System.out.println();

            example2_ComplexQueries();
            System.out.println();

            example3_ChatHistory();
            System.out.println();

            example4_EncryptedDatabase();
            System.out.println();

            example5_Transactions();
            System.out.println();

            logger.debug("All examples completed successfully!");

        } catch (Exception e) {
            logger.error("Error running examples", e);
        }
    }

    /**
     * DB 파일이 존재하면 삭제하는 헬퍼 메서드
     */
    private static void deleteDbFileIfExists(String dbPath) {
        File dbFile = new File(dbPath);
        if (dbFile.exists()) {
            if (dbFile.delete()) {
                logger.debug("Previous database file deleted: {}", dbPath);
            } else {
                logger.warn("Failed to delete database file: {}", dbPath);
            }
        }
    }

    /**
     * 단일 예제 실행용 메인 메서드 (테스트용)
     */
    public static void main(String[] args) {
        runAllExamples();
    }
}
