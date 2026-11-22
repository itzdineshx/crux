# CRUX Database Architecture & Schema Specification

**Database File:** `openfield.db`  
**Current Room Version:** 8  
**ORM:** Android Room 2.7.2 / SQLite (with SQLite FTS4 Virtual Tables)  
**Package:** `com.openfield.app.data.local`  

---

## 1. Overview & Invariants

1. **Database Identity:** The database filename remains `openfield.db` for full backward compatibility across all updates.
2. **Offline Local Persistence:** 100% on-device storage. No cloud database synchronization or telemetry logging.
3. **Non-Destructive Migrations:** Room database builder is configured with `.fallbackToDestructiveMigration(dropAllTables = false)`. Every schema transition from Version 3 through Version 8 is supported via explicit, deterministic migration scripts (`MIGRATION_3_4`, `MIGRATION_4_5`, `MIGRATION_5_6`, `MIGRATION_6_7`, `MIGRATION_7_8`).

---

## 2. Entity & Table Inventory

The schema consists of **15 standard tables** and **1 FTS4 virtual table**:

### 2.1 Conversations & Messages
- **`chat_sessions`** (PK: `id`)
  - Columns: `id` (TEXT), `title` (TEXT), `createdAt` (INTEGER), `updatedAt` (INTEGER), `mode` (TEXT), `isPinned` (INTEGER).
  - Purpose: Manages multi-turn conversation sessions.
- **`chat_messages`** (PK: `id`)
  - Columns: `id` (TEXT), `sessionId` (TEXT), `role` (TEXT), `content` (TEXT), `timestamp` (INTEGER), `imageUri` (TEXT), `sourceDocumentsJson` (TEXT), `status` (TEXT), `tokenCount` (INTEGER).
  - Indexes: `index_chat_messages_sessionId` on `sessionId`.
  - Relationship: Referenced by `sessionId`. Cleaned up atomically via `ChatDao.deleteMessagesForSession(sessionId)`.

### 2.2 Documents, Chunking & Full-Text Search
- **`documents`** (PK: `id`)
  - Columns: `id` (TEXT), `title` (TEXT), `uriString` (TEXT), `mimeType` (TEXT), `sizeBytes` (INTEGER), `pageCount` (INTEGER), `importedAt` (INTEGER), `chunkCount` (INTEGER), `status` (TEXT).
- **`document_chunks`** (PK: `rowid`)
  - Columns: `rowid` (INTEGER, Autoincrement), `documentId` (TEXT), `pageNumber` (INTEGER), `chunkIndex` (INTEGER), `content` (TEXT).
  - Indexes: `index_document_chunks_documentId` on `documentId`.
- **`document_chunks_fts`** (FTS4 Virtual Table)
  - Virtual Columns: `content` (TEXT).
  - External content table backing `document_chunks` for ultra-fast BM25 / token matching (< 80 ms latency).

### 2.3 Knowledge Packs & Offline Articles
- **`knowledge_packs`** (PK: `id`)
  - Columns: `id` (TEXT), `title` (TEXT), `description` (TEXT), `size` (TEXT), `isInstalled` (INTEGER), `category` (TEXT), `iconColorHex` (INTEGER), `topicsJson` (TEXT).
- **`knowledge_pack_articles`** (PK: `id` — Added in Schema v8)
  - Columns: `id` (TEXT), `packId` (TEXT), `title` (TEXT), `section` (TEXT), `content` (TEXT), `tagsJson` (TEXT), `orderIndex` (INTEGER).
  - Indexes: `index_knowledge_pack_articles_packId` on `packId`, `index_knowledge_pack_articles_section` on `section`.
  - Purpose: Stores offline curated technical knowledge articles with instant search.

### 2.4 Evidence & Saved Answers
- **`saved_answers`** (PK: `id` — Added in Schema v8)
  - Columns: `id` (TEXT), `question` (TEXT), `answer` (TEXT), `sourceTitle` (TEXT), `sourceType` (TEXT), `savedAt` (INTEGER).
  - Indexes: `index_saved_answers_savedAt` on `savedAt`.

### 2.5 Workspaces & Diagnostic Sessions
- **`writing_drafts`** (PK: `id` — Added in Schema v4)
  - Columns: `id` (TEXT), `title` (TEXT), `category` (TEXT), `tone` (TEXT), `content` (TEXT), `wordCount` (INTEGER), `updatedAt` (INTEGER).
  - Indexes: `index_writing_drafts_updatedAt` on `updatedAt`.
- **`troubleshoot_sessions`** (PK: `id`)
  - Columns: `id` (TEXT), `problemStatement` (TEXT), `deviceCategory` (TEXT), `status` (TEXT), `stepsJson` (TEXT), `activeStepIndex` (INTEGER), `createdAt` (INTEGER), `updatedAt` (INTEGER).
- **`learning_sessions`** (PK: `id`)
  - Columns: `id` (TEXT), `topic` (TEXT), `level` (TEXT), `outlineJson` (TEXT), `currentConceptIndex` (INTEGER), `createdAt` (INTEGER), `updatedAt` (INTEGER).

### 2.6 Knowledge Collections & Polymorphic Sources
- **`knowledge_collections`** (PK: `id` — Added in Schema v5)
  - Columns: `id` (TEXT), `name` (TEXT), `description` (TEXT), `colorHex` (INTEGER), `createdAt` (INTEGER), `updatedAt` (INTEGER).
  - Indexes: `index_knowledge_collections_updatedAt` on `updatedAt`.
- **`collection_source_cross_ref`** (Composite PK: `[collectionId, sourceId]` — Added in Schema v5)
  - Columns: `collectionId` (TEXT), `sourceId` (TEXT), `sourceType` (TEXT), `addedAt` (INTEGER).
  - Foreign Key: `collectionId` references `knowledge_collections(id)` ON DELETE CASCADE.
  - Indexes: `index_collection_source_cross_ref_collectionId` on `collectionId`, `index_collection_source_cross_ref_sourceId` on `sourceId`.

### 2.7 Task Automation & Context Continuity
- **`task_sessions`** (PK: `id` — Added in Schema v6)
  - Columns: `id` (TEXT), `title` (TEXT), `createdAt` (INTEGER), `updatedAt` (INTEGER), `status` (TEXT), `sourceWorkspace` (TEXT), `targetWorkspace` (TEXT), `contextPayload` (TEXT), `tagsJson` (TEXT).
  - Indexes: `index_task_sessions_updatedAt` on `updatedAt`, `index_task_sessions_status` on `status`.
- **`task_items`** (PK: `id` — Added in Schema v7)
  - Columns: `id` (TEXT), `title` (TEXT), `description` (TEXT), `status` (TEXT), `priority` (TEXT), `dueDate` (INTEGER, Nullable), `createdAt` (INTEGER), `updatedAt` (INTEGER), `subtasksJson` (TEXT), `linkedSourceIdsJson` (TEXT).
  - Indexes: `index_task_items_updatedAt` on `updatedAt`, `index_task_items_status` on `status`, `index_task_items_priority` on `priority`.

### 2.8 App Settings & Local Memory
- **`app_settings`** (PK: `key`)
  - Columns: `key` (TEXT), `value` (TEXT).
  - Stores structured memories (under key `user_structured_memories`) with automated redaction of sensitive credentials and credit cards.

---

## 3. Migration Roadmap (Version 3 $\rightarrow$ Version 8)

| Migration | Scope / Added Tables | Changes Applied |
|---|---|---|
| **v3 $\rightarrow$ v4** | `writing_drafts` | Added dedicated document writing workspace with word counts and tone metadata. |
| **v4 $\rightarrow$ v5** | `knowledge_collections`, `collection_source_cross_ref` | Added polymorphic knowledge collections and cross-reference joins with CASCADE deletion on collections. |
| **v5 $\rightarrow$ v6** | `task_sessions` | Added cross-workspace handoff context sessions. |
| **v6 $\rightarrow$ v7** | `task_items` | Added AI-decomposed task planning checklists with subtask tracking and priority filtering. |
| **v7 $\rightarrow$ v8** | `knowledge_pack_articles`, `saved_answers` | Added offline articles for knowledge packs and standalone grounded Q&A answer bookmarks. |

---

## 4. Deletion & Cleanup Integrity Guarantees

1. **Session Deletion:**
   Deleting a chat session invokes `ChatDao.deleteSession(sessionId)`, `ChatDao.deleteMessagesForSession(sessionId)`, and `CollectionDao.removeSourceFromAllCollections(sessionId, "CONVERSATION")`.
2. **Document Deletion:**
   Deleting a document invokes `DocumentDao.deleteDocument(docId)`, `DocumentDao.deleteChunksForDocument(docId)`, and `CollectionDao.removeSourceFromAllCollections(docId, "DOCUMENT")`.
3. **Collection Deletion:**
   Deleting a collection automatically cascades via SQLite Foreign Key to remove all referencing rows in `collection_source_cross_ref`, while preserving the underlying documents, notes, and chats intact.
4. **Full Factory Reset (`clearAllUserData()`):**
   Atomically purges all 15 user tables, wipes `LocalMemoryManager`, and resets preferences without touching the 2.588 GB on-device model file.

---

## 5. Backup & Restore Scope Specification (DECISION-01 & P6)

To maintain instantaneous, portable, zero-memory-spike JSON exports on 6 GB mobile devices, `BackupManager` strictly bounds its scope to lightweight, structured textual user state:

### Tables Included in Backup (`crux_backup` v1):
1. `chat_sessions`
2. `chat_messages`
3. `writing_drafts`
4. `troubleshoot_sessions`
5. `learning_sessions`

### Tables Excluded from Backup (Documented Architectural Boundaries):
1. `documents` & `document_chunks` / `document_chunks_fts`: Heavy binary PDF files and tokenized FTS chunks. Original files remain in the user's Android storage; re-indexing on restore avoids multi-gigabyte JSON export crashes.
2. `knowledge_packs` & `knowledge_pack_articles`: Distributed as verified, deterministic ZIP archives; can be re-installed on demand from the offline catalog.
3. `collections` & `collection_source_cross_ref`: Cross-reference structures pointing to document/pack IDs.
4. `tasks`: Ephemeral task and background orchestration queues.
5. `saved_answers`: Chunk-grounded QA references.
6. `local_memories`: On-device preferences extracted by `LocalMemoryManager`; device-specific context.
7. `settings`: Hardware and display preferences (e.g. font scale, theme mode).
