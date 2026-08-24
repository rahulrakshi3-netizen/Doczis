# Doczis — Smart Document Hub

Doczis is an offline-first Android document toolkit that brings all everyday
document tasks into one app: PDF tools, OCR text scanning, document viewers,
and a built-in AI assistant powered by Google Gemini.

> BCA Final Year Project · Kotlin · Min SDK 26 (Android 8.0) · Target SDK 34

## Features

**PDF Tools (all offline, on-device)**
- Merge & split PDFs
- Compress files
- Reorder / delete pages (drag & drop)
- Password-protect (AES) & unlock PDFs
- Watermark PDFs
- Sign PDFs with your finger
- Images → PDF and PDF → Images conversion

**Scan & View**
- OCR text extraction from images (ML Kit, on-device)
- Built-in PDF viewer with zoom/pan
- DOCX & PPTX text viewing
- Image viewer

**AI Assistant (Gemini)**
- Chat with any document — ask questions about its content
- One-tap summaries and analysis
- Streaming responses

**Other**
- Recent-files history (Room database)
- Light / dark theme
- Saves output to `Downloads/Doczis/<Tool>/`
- In-app updates via GitHub releases

## Tech Stack

| Area | Technology |
|------|------------|
| Language | Kotlin |
| UI | Material 3, ViewBinding, Navigation Component |
| DI | Hilt |
| Database | Room (SQLite) + Coroutines/Flow |
| PDF engine | PDFBox for Android |
| OCR | ML Kit Text Recognition |
| AI | Google Gemini API (`gemini-2.5-flash`) via OkHttp |
| Storage | MediaStore + EncryptedSharedPreferences |

## Architecture

Single-Activity design (`MainActivity`) hosting fragments through the
Navigation Component, plus dedicated viewer Activities. The AI feature is a
self-contained module with interface/implementation separation wired by Hilt:

```
ui/            → Fragments, Activities, ViewModels (screens)
ai/            → GeminiEngine, AiRepository, prompt builder, chat memory
data/          → Room database (recent_files), repository
util/          → DocumentProcessor, FileSaveManager, SettingsManager, ...
```

See `Documentation` at the repo root for the full file-by-file source map.

## Build & Run

1. Open the project in **Android Studio** (JDK 17, SDK 34).
2. Sync Gradle.
3. Run the `app` configuration on a device or emulator.

Command line:

```powershell
.\gradlew.bat assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

### Enabling the AI assistant

The AI assistant needs a free [Google AI Studio](https://aistudio.google.com/) API key:
either put it in `local.properties` as `GEMINI_API_KEY=<your-key>`, or paste it
inside the app under **Settings → AI Assistant**. Everything else in the app
works fully offline without a key.

## Privacy

All PDF processing, compression, OCR, and file management happen entirely on
the device. Only explicit AI-assistant requests are sent to Google's Gemini
API; no other data leaves the phone.
