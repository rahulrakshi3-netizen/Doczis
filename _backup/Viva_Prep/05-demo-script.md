# 05 · Viva Demo Script (~7 minutes)

## Before the demo (checklist)
- [ ] Install fresh debug APK: `adb install -r app\build\outputs\apk\debug\app-debug.apk`
- [ ] Phone charged, screen brightness up, do-not-disturb ON
- [ ] Wi-Fi connected (AI demo needs internet)
- [ ] Gemini API key already saved in app Settings
- [ ] Test files ready in Downloads: 2 small PDFs, 1 image with clear printed text, 1 DOCX
- [ ] Dark mode toggled once beforehand so you can show it fast

## Demo order (tells a story)
1. **Splash → Home** — point out stats + recent files ("Room-backed history,
   updates reactively via Flow").
2. **Documents tab** — filter chips All/PDF/DOCX/Images; long-press actions
   (rename/delete/share).
3. **Tools grid** — name-drop categories: organize, convert, secure.
4. **Merge demo** — pick 2 PDFs → merge → snackbar → open merged file in
   built-in viewer. *Narrate: SAF pick → PDFBox on IO dispatcher → MediaStore
   save → Room insert.*
5. **In viewer** — zoom/pan; tap AI button from here (skip to step 8) OR back out.
6. **OCR scan** — Home quick-scan or Tools→OCR; scan the printed-text image;
   show extracted text; save as .txt. *"Runs fully offline via ML Kit."*
7. **Protect demo (quick)** — password-protect a PDF, then open it to show
   the password prompt. *"AES via PDFBox StandardProtectionPolicy."*
8. **AI assistant** — load one of the PDFs, ask 1–2 questions about its
   content, show streaming reply. Then Settings → show dark mode toggle +
   encrypted key storage mention.

## If something fails (fallbacks)
| Problem | Say & do |
|---------|----------|
| No internet for AI | "The assistant is cloud-based by design; every other feature is offline — let me show summarize instead" → use DocumentProcessor's local summary if available, else continue to dark mode |
| Large PDF slow | Use your prepared small test files; explain the 50-page OOM guard proactively |
| Examiner asks for code | Have Android Studio open at `MainActivity.kt` and `GeminiEngine.kt` |

## One-line closers per module
- Tools: "All processing happens locally — privacy is the core design goal."
- OCR: "On-device machine learning via ML Kit — no server round-trip."
- Storage: "MediaStore means zero storage permissions on modern Android."
- AI: "Interface-based engine design — swap Gemini for another LLM without touching UI."
