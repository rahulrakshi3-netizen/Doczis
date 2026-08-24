# Doczis — Project Reference and Change Summary

**Purpose:** This is the source-of-truth quick reference for project discussions, demos, viva preparation, and future maintenance. It reflects the current working tree as inspected on 25 August 2026. When this document conflicts with older notes, the Kotlin/XML source takes priority.

## 1. Project at a glance

Doczis is an **offline-first Android smart document hub**. It lets users open and manage PDF, DOCX, PPTX, and image files; perform common PDF operations locally; run on-device OCR; and optionally use Google Gemini to summarize or discuss documents.

| Item | Current value |
|---|---|
| Application ID | `com.doczis.app` |
| Version | 1.1 (`versionCode` 2) |
| Language / UI | Kotlin, XML layouts, ViewBinding, Material 3 |
| Android support | Min SDK 26, target/compile SDK 34, Java 17 |
| Storage | MediaStore downloads + Room/SQLite history |
| Privacy model | Document processing and OCR remain on-device; only explicit AI requests use the network |

## 2. Architecture

Doczis uses a **single-activity, fragment-based Android architecture**, with separate activities for viewers. It is not full MVVM across every screen: `HomeViewModel` and `AiAssistantViewModel` use ViewModel, while many tool screens directly coordinate UI and utility classes. The AI module follows repository and interface boundaries and is wired with Hilt.

```text
SplashActivity
      ↓
MainActivity ── NavHost + Bottom Navigation
      ├── Home / Documents / Tools / Settings / AI fragments
      ├── PdfViewerActivity
      ├── DocumentViewerActivity
      └── ImageViewerActivity
             │
 ┌───────────┼────────────────────────────────────────────────────────────┐
 │           │                                                            │
 │ Data      │ AI                                                         │
 │ FileRepository → FileDao → Room (`recent_files`)                       │
 │           │ AiAssistantViewModel → AiRepository → LLMEngine interface  │
 │           │                        → GeminiEngine → Gemini REST/SSE     │
 │           │                                                            │
 │ Utilities │ DocumentProcessor / FileSaveManager / SettingsManager      │
 │           │ PDFBox / PdfRenderer / ML Kit OCR                          │
 └───────────┴────────────────────────────────────────────────────────────┘
```

### Architectural components

| Layer / module | Responsibility | Main source locations |
|---|---|---|
| App and navigation | Application setup, splash, navigation host, file picker, update check, edge-to-edge UI | `DoczisApp.kt`, `MainActivity.kt`, `ui/splash/`, `res/navigation/nav_graph.xml` |
| UI | Tool fragments, viewer activities, adapters, layouts | `ui/`, `res/layout/` |
| Data | Recent-file persistence and reactive queries | `data/db/`, `data/repository/FileRepository.kt` |
| AI | Prompt construction, chat state/history, model abstraction, Gemini calls | `ai/` |
| Document utilities | PDF text extraction and local text helpers | `util/DocumentProcessor.kt`, `util/DocumentTextExtractor.kt` |
| File/output utilities | Save to Downloads through MediaStore/FileProvider | `util/FileSaveManager.kt` |
| Settings/security | Theme and Gemini-key settings, encrypted preferences | `util/SettingsManager.kt` |

### Dependency-injection model

- Hilt is used for the AI module: `LLMEngine`, `AiRepository`, `PromptBuilder`, conversation memory, chat history, and `SettingsManager` bindings are provided by `AiModule`.
- `DoczisApp` manually owns the Room database and `FileRepository` as lazy singletons.
- This is a mixed DI approach: valid for this project, though unifying it under Hilt would improve consistency.

## 3. Functional modules

| Module | What it does | Primary implementation |
|---|---|---|
| PDF tools | Merge, split, compress, reorder, delete pages, protect/unprotect, watermark, sign, convert and image-to-PDF | Feature fragments under `ui/`; PDFBox for manipulation |
| Document viewers | PDF zoom/pan, DOCX/PPTX text view, image view | `PdfViewerActivity`, `DocumentViewerActivity`, `ImageViewerActivity` |
| OCR | Extracts Latin-script text from selected/captured images on-device | `OcrFragment`, ML Kit Text Recognition |
| File library | Stores recent file metadata; supports reactive display/search/filter behavior | Room `recent_files` table + `FileRepository` |
| AI assistant | General chat, document Q&A, summary and analysis; supports attached images and token streaming | `AiAssistantFragment/ViewModel`, `AiRepositoryImpl`, `GeminiEngine` |

## 4. Models and data structures

### Persistent data model

`FileEntity` maps to the Room table `recent_files`:

| Field | Meaning |
|---|---|
| `id` | Auto-generated primary key |
| `fileName` | Display name of the processed/opened file |
| `filePath` | URI/path reference |
| `fileSize` | File size in bytes |
| `toolType` | Tool or feature responsible for the file |
| `createdAt` | Timestamp; used for history/order |

### AI domain models

| Model | Purpose |
|---|---|
| `AiImage` | Image payload containing MIME type and Base64 data for multimodal Gemini requests |
| `AiResult` | Sealed stream result: `TextResponse`, `StreamingToken`, `Error`, or `Done` |
| `AiModelState` | AI readiness state: idle, download/loading legacy states, ready, or error |
| `ConversationTurn` | One user query and generated response stored in in-memory conversation context |
| `Screen` | Navigation route/destination representation |
| `ToolItem` | Metadata rendered in the tools catalogue |

### AI models and request behavior

The actual current source in `GeminiEngine.kt` uses this fallback chain:

1. `gemini-3.6-flash` — primary
2. `gemini-3.1-flash-lite` — fallback after HTTP 429
3. `gemini-3.5-flash-lite` — last-resort fallback after HTTP 429

Requests go to the Google Generative Language API `v1beta`. Normal responses use `generateContent`; streamed chat uses `streamGenerateContent?alt=sse`. The app sends a text prompt and, when present, inline Base64 image parts. Generation uses temperature `0.7`. Document context is limited to **200,000 characters** before prompt construction.

> Important: Earlier README/Viva documents mention `gemini-2.5-flash`. That is outdated relative to the current `GeminiEngine.kt` working tree. Use the model chain above when describing the current app; verify names against Google’s available models before shipping, since external model availability can change.

### Local, non-LLM text logic

`DocumentProcessor` uses PDFBox to extract text and also contains lightweight local algorithms for extractive summarization, keyword extraction, sentence-relevance question answering, and simple rewrite modes. These are rule/statistics-based helpers, not trained ML models.

## 5. Key data flows

### PDF merge

`MergeFragment` → Android file picker → coroutine on `Dispatchers.IO` → PDFBox merge → `FileSaveManager` writes to `Downloads/Doczis/<Tool>/` → Room history insert → UI snackbar/notification can open the result.

### OCR

Image/camera input → ML Kit on-device text recognizer → extracted text → copy or save result. No OCR text is sent to a server by this flow.

### AI document question

AI UI → ViewModel → repository → document text capped at 200k characters + recent conversation history → prompt builder → `GeminiEngine` → Gemini SSE response → tokens appear progressively in the chat UI → completed turns enter in-memory conversation memory (maximum 100 turns).

## 6. Current change summary (uncommitted work)

The working tree contains substantial UI and AI-assistant enhancements: **868 insertions and 263 deletions across 20 tracked files**, plus new documentation/assets.

| Area | Changes visible in the current diff |
|---|---|
| AI capability | Added image-aware request models/interfaces; Gemini request bodies can include inline image data; chat can use text and images |
| AI reliability | Increased read timeout to 300 seconds; added ordered fallback on quota/rate-limit responses; added message for output truncated by token limit |
| AI UX | Updated prompt/repository/ViewModel/fragment/adapter/layouts; new assistant visual assets; improved message presentation |
| Navigation/UI | Added draggable AI floating button, edge-to-edge/inset handling, and broader FAB visibility; main/home/bottom-nav layouts updated |
| Project cleanup | Dependency/catalog and Gradle property changes; unused Home UI content removed |
| Documentation | Added README, viva-prep materials, code review, proposal and presentation assets (currently untracked) |

## 7. Dependencies that matter

| Need | Library/platform |
|---|---|
| PDF manipulation | `com.tom-roush:pdfbox-android` 2.0.27.0 |
| PDF rendering | Android `PdfRenderer` |
| OCR | Google ML Kit Text Recognition 19.0.1 |
| Database/reactivity | Room 2.8.4 + Kotlin Flow/coroutines |
| AI networking | OkHttp 4.12.0 + Gemini REST/SSE |
| Secure preference storage | AndroidX Security Crypto 1.1.0 |
| Navigation/UI | Navigation Component 2.7.7, Material 3, ViewBinding |
| DI | Hilt 2.60.1 |

## 8. Constraints and known risks

- AI is cloud-based and requires an API key. The rest of the app is designed to work offline.
- `PdfViewerActivity` uses bitmap rendering and limits PDF rendering to 50 pages as an out-of-memory safeguard.
- Only template tests are present; a full automated test suite has not been implemented.
- `security-crypto` APIs are deprecated; a future version should migrate key handling directly to Android Keystore APIs.
- The app mixes manual singleton wiring and Hilt; moving the database/repository into Hilt is a sensible cleanup.
- `REQUEST_INSTALL_PACKAGES` is included for release updates; it needs policy review before a Play Store distribution.

## 9. Best source locations for future questions

| Question area | Read first |
|---|---|
| Build/version/dependencies | `app/build.gradle.kts`, `gradle/libs.versions.toml` |
| App permissions/exported components | `app/src/main/AndroidManifest.xml` |
| Navigation and app shell | `MainActivity.kt`, `res/navigation/nav_graph.xml` |
| AI behavior/model choices | `ai/inference/GeminiEngine.kt`, `ai/repository/AiRepositoryImpl.kt`, `ai/prompt/PromptBuilderImpl.kt` |
| AI UI | `ui/aiassistant/` and its XML layouts |
| Recent-files database | `data/db/`, `data/repository/FileRepository.kt` |
| PDF/document/OCR processing | `util/DocumentProcessor.kt`, `util/DocumentTextExtractor.kt`, relevant `ui/<tool>/` fragment |
| Output saving | `util/FileSaveManager.kt` |

