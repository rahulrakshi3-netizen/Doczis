# 01 · Project Overview

## What is Doczis?
Doczis ("Smart Document Hub") is an Android app that replaces 5–6 separate
apps with one offline-first toolkit for everyday document work:
PDF manipulation, OCR scanning, document viewing, file management, and an
AI assistant that answers questions about your documents.

## Problem Statement
Students and office users juggle multiple apps to merge PDFs, scan text,
compress files, sign documents, and understand long reports. Existing free
apps are ad-heavy, upload private documents to servers, or hide basic tools
behind paywalls.

## Objectives
1. Provide core PDF operations (merge, split, compress, protect, sign,
   watermark, reorder, convert) fully offline on-device.
2. Extract printed text from images using on-device OCR.
3. View PDF/DOCX/PPTX/images inside the app without third-party apps.
4. Add an AI assistant (Google Gemini) to summarize documents and answer
   natural-language questions about them.
5. Keep a searchable history of processed files with quick re-open.

## Scope
| In scope | Out of scope |
|----------|--------------|
| Android app (8.0+) | iOS/web versions |
| PDF/DOCX/PPTX/image handling | Scanned-PDF OCR (image-only OCR) |
| Gemini cloud chat assistant | On-device LLM inference |
| Single-user local data | Cloud sync/accounts |

## Modules
1. **Tools module** — 12 PDF tool fragments (merge/split/compress/…)
2. **Scan module** — ML Kit OCR → copy/save text
3. **Viewers** — PdfViewerActivity, DocumentViewerActivity, ImageViewerActivity
4. **Library module** — Room-backed recent files, search, filters
5. **AI module** — GeminiEngine, prompt builder, conversation memory
6. **Platform services** — MediaStore saving, notifications, encrypted settings, update checker

## Platform Highlights
- Min SDK 26 (Android 8.0) → covers ~97% of active devices
- Target/Compile SDK 34
- Language: 100% Kotlin

## Outcome
A single installable APK (~17 MB release) demonstrating real-world use of
Android Jetpack (Navigation, Room, Lifecycle, Hilt), document processing
libraries (PDFBox, ML Kit), secure storage, and modern REST/SSE AI
integration.
