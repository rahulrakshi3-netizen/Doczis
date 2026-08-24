# Doczis — Code Review Report

Date: 24 August 2026 · Reviewer: prepared for BCA final-year viva

## Verdict

The project **compiles cleanly from source** (`gradlew assembleDebug` →
BUILD SUCCESSFUL) and is feature-complete for demonstration: 12+ PDF tools,
OCR, three viewers, Room history, Gemini AI assistant with streaming,
light/dark themes, and an update checker.

---

## 1. Strengths (say these in viva)

1. **Offline-first philosophy** — every document operation (merge, split,
   compress, protect, OCR) runs on-device; only explicit AI chat calls use
   the network.
2. **Clean AI module boundaries** — `ai/` package exposes interfaces
   (`LLMEngine`, `AiRepository`, `PromptBuilder`, `ConversationMemory`) bound
   to implementations via Hilt (`AiModule`). The cloud engine could be swapped
   without touching UI code.
3. **Memory-aware rendering** — `PdfViewerActivity` caps pages at 50, limits
   bitmap height, catches `OutOfMemoryError` with progressive fallback
   scaling, and pre-checks heap via `MemoryMonitor`.
4. **Secure key storage** — Gemini API keys stored with
   `EncryptedSharedPreferences` (Android Keystore-backed).
5. **Modern storage** — saves via MediaStore into `Downloads/Doczis/<Tool>/`,
   no broad storage permissions needed on Android 10+.
6. **UX polish** — click debouncing, custom snackbars with open-file actions,
   notification channels, search, filter chips, drag-and-drop reordering.

## 2. Fixed during this review

| Issue | Action |
|-------|--------|
| Unused libraries inflating APK & inviting unanswerable viva questions | Removed WorkManager, ML Kit Translate, hilt-work, hilt-navigation-fragment, androidx.gridlayout, ViewPager2 |
| Orphaned version-catalog entries (desktop pdfbox, pdfium) never referenced | Removed from `libs.versions.toml` |
| Root `Documentation` described abandoned llama.cpp/JNI/RAG architecture contradicting actual Gemini code | Fully rewritten to match current source |

Rebuild verified green after all changes.

## 3. Remaining issues (know these before viva)

### High priority (be ready to answer)
1. **API key hygiene** — your real Gemini key sits in `local.properties`
   (gitignored, OK locally) but has been shared outside the machine. Rotate
   it in Google AI Studio after submission. Never paste it into reports or
   slides.
2. **No automated tests** — `test/` and `androidTest/` contain template stubs
   only. If asked: testing strategy was manual black-box testing of each tool
   flow; JUnit/Espresso coverage is listed under future scope.
3. **PDF viewer >50-page files** — pages beyond 50 are not rendered (cap is
   an OOM guard). Honest answer: rendering is bitmap-based rather than a
   paged RecyclerView; production apps would stream pages lazily.

### Medium priority
4. **Mixed page sizes render wrong aspect ratios** — constant render width
   assumption in `PdfViewerActivity`.
5. **Landscape images get white margins** in Image-to-PDF (uniform portrait
   page choice — deliberate tradeoff documented in Documentation §6).
6. **Deprecated crypto APIs** — `security-crypto` 1.1.0 APIs used by
   `SettingsManager` show deprecation warnings; Google has deprecated the
   library itself. Future work: migrate to Keystore directly.
7. **Mixed DI styles** — AI module uses Hilt; DB/repo/settings are wired
   manually in `DoczisApp`. Works correctly, but consistency would be nicer.
8. **kapt instead of KSP** for Room/Hilt annotation processing — slower
   builds; KSP migration is standard modernization path.

### Low priority / cosmetic
9. Stray build artifacts at repo root: `classes.jar`, empty `docx_render/`
   folder, log files (all gitignored or harmless).
10. `allowBackup="true"` in manifest — Android auto-backup could include app
    prefs; minor privacy consideration.
11. `REQUEST_INSTALL_PACKAGES` permission — required for GitHub-release
    updates; would be rejected by Play Store policy (fine for academic
    distribution).

## 4. Architecture Map (whiteboard-ready)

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
      │ FileSaveManager       │  Hilt DI wires AI module;
      │ SettingsManager(Enc.) │  DoczisApp wires the rest
      └───────────────────────┘
```

Data flow example — Merge PDF:
`ToolsFragment` → pick files (FAB/SAF) → `MergeFragment` → PDFBox merge in
IO coroutine → `FileSaveManager` (MediaStore) → insert row in Room →
Snackbar/notification with open action.
