# Jobs

Local-first Android job hunting app. Swipe a feed of public listings, tailor a packet on your own PC, then **you** open the employer’s apply page. The app never POSTs an application.

Inference talks to a llama.cpp server on `127.0.0.1:8080` through USB `adb reverse`. No cloud LLM.

## Layout

```
app/     Android app (package `app.local.jobs`)
host/    Windows Vulkan llama-server helper (downloads model on first run)
```

## Run the host (Windows)

Needs a GPU that can load a ~12.5 GB GGUF (Qwen 3.8 27B Q3). First run fetches llama.cpp Vulkan and the model into `host/models/` (gitignored).

```powershell
cd host
.\Start-JobAgentHost.ps1
```

Keep the phone plugged in with USB debugging on. The script maintains `adb reverse tcp:8080 tcp:8080`.

Health: http://127.0.0.1:8080/health

## Build the app

Android Studio, or:

```powershell
.\gradlew.bat assembleDebug
```

Install the debug APK, then start the host so the phone can reach the model.

## Job sources

Public ATS JSON (Greenhouse / Lever / Ashby watchlist), Remotive / RemoteOK / Jobicy feeds, and Android Share of a job URL.

Not included: LinkedIn/Naukri scraping, paid job APIs, auto-submit.

## Privacy

- Resume, GitHub token, and applications stay in on-device SQLite
- Opening an apply URL does not submit
- Do not commit `local.properties`, keystores, GGUF weights, or `host/bin/`
