# 04 · Expected Viva Questions & Model Answers

## A. Project basics
1. **What does your project do in one sentence?**
   Doczis is an offline-first Android app that combines PDF tools, OCR
   scanning, document viewing, and a Gemini-powered AI assistant in one place.
2. **Why this project?**
   Document tasks are fragmented across ad-heavy apps that upload private
   files to servers; Doczis keeps processing on-device and is free of ads.
3. **What is your role vs team size?**
   State honestly (solo/team); be ready to explain any file they open.
4. **Which SDLC model did you follow?**
   Incremental/iterative: core tools first, then viewers, then AI module —
   each increment was a working build.
5. **What are the hardware/software requirements?**
   Any Android 8.0+ device; Android Studio, JDK 17, SDK 34 to build.

## B. Kotlin & Android fundamentals
6. **Difference between `val` and `var`?** Immutable vs mutable reference.
7. **What are coroutines? Why not threads?**
   Lightweight, structured concurrency; `Dispatchers.IO` for disk work
   without blocking main thread; scopes cancel automatically with lifecycle.
8. **What is a Flow? Where used?**
   Cold async stream; Room queries return Flow so file lists update reactively.
9. **What is an Activity vs Fragment?**
   Activity = screen container with its own lifecycle entry in manifest;
   Fragment = reusable UI section inside one; Doczis uses 1 activity + many fragments.
10. **What is the Android lifecycle? Which callbacks did you handle?**
    onCreate/onDestroy at minimum: DB init, renderer release in viewers,
    coroutine scope tied to lifecycle.
11. **What is Intent? ACTION_VIEW usage?**
    Viewer activities register mime-type intent filters so other apps can
    "Open with Doczis".
12. **What permissions does the app need and why?**
    Legacy storage (≤Android 9/10), notifications (13+), internet (AI only),
    camera (scan), install-packages (GitHub updates). MediaStore avoids broad
    storage permission on modern Android.

## C. Architecture & design
13. **Explain your architecture.**
    Single-activity + Navigation Component fragments; data layer =
    repository over Room; isolated AI module behind interfaces. See diagram doc.
14. **Is it MVVM?**
    Partly — AI screen uses ViewModel; list screens observe Room Flow
    directly. Deliberate simplicity tradeoff; full MVVM is future scope.
15. **What is dependency injection? Why Hilt?**
    Providing dependencies instead of constructing them inside consumers;
    Hilt generates the wiring at compile time and integrates with Android
    lifecycle classes.
16. **Why single-activity?**
    Shared chrome (bottom nav), consistent back-stack handling via Nav Component,
    less overhead than per-screen activities.
17. **How do two Activities coexist with navigation?**
    Viewers are separate activities because they need full-screen, independent
    task behavior and VIEW intent filters.

## D. Feature-specific
18. **How does merge actually work?**
    PDFBox `PDFMergerUtility` appends documents in IO coroutine → save via
    MediaStore → insert history row.
19. **How is password protection implemented?**
    PDFBox `StandardProtectionPolicy` + `AccessPermission`, AES encryption;
    owner/user password distinction.
20. **How does OCR work?**
    ML Kit `TextRecognizer` processes the bitmap on-device; returns blocks/
    lines which I join into text; no server call.
21. **How do you view DOCX files?**
    DOCX/PPTX are ZIP archives; I unzip and parse the XML (`w:t` elements)
    to extract text.
22. **What happens with a 200-page PDF?**
    Viewer caps rendering at 50 pages as an OOM guard; future work is lazy
    paged rendering.
23. **Where do output files go?**
    Public folders `Downloads/Doczis/<ToolName>/` through MediaStore — user
    keeps ownership, no storage permission needed on API 29+.

## E. Database
24. **What schema does Room generate?** One table `recent_files(id PK,
    fileName, filePath, fileSize, toolType, createdAt)`.
25. **What is @Entity/@Dao/@Database?** Table mapping / query interface /
    database holder, verified at compile time.
26. **How does UI know data changed?** DAO methods return `Flow`; Room emits
    on every table write.
27. **Why not store files in DB?** Only metadata stored; blobs in DB bloat it
    and defeat the OS file model.

## F. AI assistant
28. **Which model? Why?** gemini-2.5-flash — fast, long context, free tier.
29. **How do you send a whole document?** Extract text offline (PDFBox/XML),
    prepend to prompt, cap ~200K chars to fit context window.
30. **What is streaming?** Server-Sent Events — tokens arrive progressively;
    I append them to the chat bubble live.
31. **Does AI see my files?** Only text explicitly sent during an AI request;
    all tool operations stay local.
32. **What if there's no internet?** Graceful error state; every other feature
    remains fully functional.
33. **How is the API key protected?** EncryptedSharedPreferences backed by
    Android Keystore; never hardcoded in source.
34. **Conversation memory?** Ring buffer of recent turns included in prompt;
    full JSON history persisted per document.

## G. Security & quality
35. **How do you prevent crashes on huge images/PDFs?**
    MemoryMonitor heap pre-checks, bitmap bounds clamping, try/catch OOM with
    progressive downscaling fallback.
36. **Duplicate clicks?** Global 400 ms debounce utility.
37. **Testing approach?** Manual black-box per feature; automated JUnit/Espresso
    listed as future scope (be honest).
38. **What is ProGuard/R8 here for?** Release builds minify + shrink resources
    (`isMinifyEnabled = true`) reducing APK size and obfuscating code.

## H. Limitations & future scope (expect these!)
39. **Limitations:** >50-page viewer cap; mixed page-size aspect distortion;
    landscape-image margins in Image-to-PDF; OCR limited to Latin scripts;
    AI needs internet; no automated tests yet.
40. **Future scope:** lazy PDF rendering (paged RecyclerView); KSP migration;
    full MVVM/Compose rewrite; more OCR languages; on-device LLM option;
    cloud sync; Play Store release.

## I. Curveball questions
41. **If two people edit the same file?** App is read/process-only on inputs;
    outputs are new files — no concurrent-write problem.
42. **What's the APK size and why?** ~17 MB release (~83 MB debug): PDFBox +
    ML Kit libraries dominate; R8 shrinks debug→release.
43. **What would you do differently?** Start with Compose + KSP + full test
    suite; prototype the AI integration earlier since it reshaped the design.
