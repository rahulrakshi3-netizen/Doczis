# 02 · Architecture Guide

## High-level pattern
**Single-Activity + Fragments (Navigation Component)** with dedicated viewer
Activities, a thin data layer over Room, and an isolated AI module.
Not full MVVM everywhere — only AI uses ViewModel; screens observe Room via
Flow and lifecycle scopes. Be honest about this if asked: it was a deliberate
simplicity tradeoff for a one-developer project.

```
┌──────────────────────────────────────────────────────────┐
│                      UI LAYER                            │
│  SplashActivity → MainActivity (BottomNav + NavHost)     │
│  Fragments: Home · Documents · Tools · Settings · AI     │
│  Activities: PdfViewer · DocumentViewer · ImageViewer    │
│  ViewModels: HomeViewModel · AiAssistantViewModel        │
└───────────────┬──────────────────────────┬───────────────┘
                │                          │
      ┌─────────▼─────────┐      ┌─────────▼──────────────┐
      │   DATA LAYER      │      │      AI MODULE          │
      │ FileRepository    │      │ AiRepositoryImpl        │
      │      ↓            │      │  ├ PromptBuilderImpl    │
      │ FileDao (Flow)    │      │  ├ ConversationMemory   │
      │      ↓            │      │  ├ ChatHistoryManager   │
      │ Room: recent_files│      │  └ LLMEngine            │
      └───────────────────┘      │       ↓ GeminiEngine    │
                                 │     OkHttp REST/SSE →   │
      ┌───────────────────────┐  │     gemini-2.5-flash    │
      │    UTILITIES          │  └─────────────────────────┘
      │ DocumentProcessor     │
      │  (PDFBox extract)     │  ML Kit OCR (on-device)
      │ FileSaveManager       │
      │ SettingsManager(Enc.) │  Hilt DI wires AI module;
      └───────────────────────┘  DoczisApp wires the rest
```

## Component walkthrough

### Entry & navigation
- `DoczisApp` (`@HiltAndroidApp`) — creates DB, SettingsManager, notification channels at app start.
- `SplashActivity` — video splash, launcher activity → routes to `MainActivity`.
- `MainActivity` — hosts `NavHostFragment`; BottomNavigationView with 4 tabs;
  FAB opens the system file picker; hides nav/FAB on AI & Settings tabs using
  `addOnDestinationChangedListener`.
- `nav_graph.xml` — all fragment destinations; routes defined in `Screen.kt`.

### Data layer (3 classes + repository)
- `FileEntity` — table `recent_files`: id, fileName, filePath, fileSize,
  toolType, createdAt.
- `FileDao` — returns `Flow<List<FileEntity>>` so UI updates reactively on any
  insert/delete/rename; supports search + type filters.
- `AppDatabase` — Room database v1.
- `FileRepository` — single facade the UI calls; keeps DAO off the UI layer.

### PDF tools
Each tool is a fragment under `ui/<tool>/`. Common pattern:
1. User picks files (Storage Access Framework / photo picker).
2. Processing runs inside `lifecycleScope.launch(Dispatchers.IO)` so the UI
   never blocks.
3. Result saved through `FileSaveManager` (MediaStore → `Downloads/Doczis/ToolName/`).
4. Row inserted into Room; Snackbar/notification offers "Open".

Library notes:
- **PDFBox-android**: merge/split/delete/reorder/watermark/sign/protect
  (AES via `StandardProtectionPolicy.setPreferAES(true)`).
- **android.graphics.pdf.PdfDocument**: Image-to-PDF rendering (1190×1684 pt pages).
- **PdfRenderer**: viewing/thumbnails/compression.

### Viewers
- `PdfViewerActivity` — renders pages to bitmaps, stacks them in a scroll view
  with pinch-zoom (`ZoomableImageView`). OOM guards: ≤50-page cap, height
  clamp, progressive fallback scaling on OutOfMemoryError.
- `DocumentViewerActivity` — unzips DOCX/PPTX (they are ZIP archives), parses
  `word/document.xml` / slide XML for text (`DocumentTextExtractor`).
- `ImageViewerActivity` — zoomable image display.

### OCR flow
Pick/capture image → `TextRecognitionClient` (ML Kit, on-device Latin model)
→ recognized text → user copies or saves `.txt`. Also reachable from Home's
quick-scan.

### AI module (the part examiners probe)
```
AiAssistantFragment ⇄ AiAssistantViewModel (@HiltViewModel)
        ↓
AiRepositoryImpl  ← PromptBuilderImpl (system prompt + doc text + history)
        ↓              ConversationMemoryImpl (recent-turn ring buffer)
GeminiEngine (LLMEngine interface)
        ↓ OkHttp POST https://generativelanguage.googleapis.com/v1beta
          model=gemini-2.5-flash   (SSE streaming for token-by-token replies)
ChatHistoryManagerImpl — JSON history per document in filesDir
```
- Document context = extracted text (PDFBox/DOCX parser), capped ~200K chars.
- API key: Settings (EncryptedSharedPreferences) or gradle `GEMINI_API_KEY`.
- Interface `LLMEngine` means the cloud engine can be swapped (e.g., back to
  on-device) without touching UI/repository code — good design point to mention.

### Dependency injection strategy (be precise if asked)
- **Hilt** used where it shines: `@HiltAndroidApp`, `@AndroidEntryPoint` on
  MainActivity/AiAssistantFragment/SettingsFragment/PdfViewerActivity/
  ImageViewerActivity, `@HiltViewModel` for AI chat, `AiModule` bindings.
- Non-AI singletons (DB, repo, settings) constructed manually in `DoczisApp`
  and passed explicitly — simple, deterministic, zero reflection overhead.

## Three flows you should be able to narrate cold
1. **Merge PDFs:** Tools → Merge → SAF pick N files → IO coroutine merges via
   PDFBox → save MediaStore → Room insert → snackbar open.
2. **OCR scan:** Home quick-scan → camera/pick → ML Kit recognizer processes
   bitmap → result screen → copy/save .txt → Room insert.
3. **AI Q&A:** Open PDF → AI button → fragment loads extracted text into
   prompt builder → user question → GeminiEngine SSE stream → tokens appended
   to bubble → history persisted as JSON.
