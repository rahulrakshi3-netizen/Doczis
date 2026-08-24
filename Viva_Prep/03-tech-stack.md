# 03 · Tech Stack — What & Why (viva one-liners)

| Technology | What it is | Why I chose it (30-second answer) |
|------------|-----------|-----------------------------------|
| **Kotlin** | Official Android language | Concise, null-safe, coroutines for async; Google-recommended over Java |
| **Material 3** | Google's design system | Modern look out-of-the-box, dark theme support, consistent components |
| **Navigation Component** | Jetpack fragment routing | Type-safe single-activity navigation, handles back stack automatically |
| **ViewBinding** | Compile-time view access | Null-safe view references; avoided findViewById boilerplate |
| **Room** | SQLite ORM (Jetpack) | Compile-time SQL verification, Flow-based reactive queries — UI auto-updates when files are added |
| **Coroutines + Flow** | Kotlin async/streaming | Non-blocking IO for file ops; Flow makes the Room table observable |
| **Hilt** | DI framework (Dagger) | Removes manual factory boilerplate; standard on Android; used for AI module |
| **PDFBox (tom-roush port)** | PDF manipulation library | Pure-Java: merge/split/encrypt/watermark work fully offline; no native .so needed |
| **PdfRenderer** | Android platform API | Hardware-accelerated page rendering for the viewer without extra dependencies |
| **ML Kit Text Recognition** | On-device OCR | Runs offline on-device, no per-scan cost, fast Latin-script recognition |
| **Gemini API (gemini-2.5-flash)** | Cloud LLM REST API | State-of-the-art quality with free tier; SSE streaming gives token-by-token chat UX |
| **OkHttp** | HTTP client | Reliable REST + SSE support, interceptors for timeouts/retries |
| **MediaStore** | Storage framework API | Saves to public Downloads without any storage permission on Android 10+ |
| **EncryptedSharedPreferences** | Jetpack Security | API keys encrypted at rest via Android Keystore |
| **WorkManager** | Background work (removed) | Was declared but never needed — removed in cleanup; mention if asked about dependency hygiene |

## Likely "why not X?" questions

**Why Gemini instead of ChatGPT/local LLM?**
Free tier, excellent long-context document understanding, simple REST
integration, streaming. A local LLM was prototyped earlier (llama.cpp) but a
~500 MB model download and slow phone CPUs made cloud inference the better
engineering tradeoff for this use case.

**Why PDFBox instead of iText?**
iText's Android license is commercial/aggressive; PDFBox is Apache-2.0.

**Why Room instead of raw SQLite?**
Compile-time query checking, Flow integration, migration tooling.

**Why ViewBinding and not Compose?**
Stable XML tooling and mature Material components for tool-heavy screens;
Compose adoption is future scope.

**Why kapt and not KSP?**
Project started before KSP support stabilized for Hilt/Room combo; KSP
migration is listed as future work.
