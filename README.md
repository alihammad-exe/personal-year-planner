# Year Planner

Hey! I'm **Ali Hammad** (`@alihammad-exe`), and this is **Year Planner** (`com.agon.app`) — an offline-first Android planning app I built using Kotlin and Jetpack Compose.

Most planner apps either try to do way too much or lock all your data inside a proprietary cloud database. I wanted something calm, fast, and structured around how a real year actually unfolds: **big annual goals -> monthly milestones -> daily tasks**, with everything backed by plain Markdown files on your phone.

---

## Download & Install

You don't need to compile anything to try it out:
1. Go to the [**Releases**](https://github.com/alihammad-exe/personal-year-planner/releases) page.
2. Download **`app-debug.apk`** from the latest release.
3. Open it on your Android device (**Android 7.0 / API 24+**). Allow **Install unknown apps** if Android asks.

---

## How the App Is Intended to Work

Year Planner is built around a simple top-down flow so you don't lose sight of *why* you're doing your daily tasks:

1. **Workspaces** — Separate areas of your life (for example: *University*, *Personal*, *Projects*). Each workspace has its own color, folder, goals, milestones, tasks, and period reflections.
2. **Goals (`Annual/Goals/*.md`)** — Your big-picture targets for the year. A goal can have a category, priority, color, start/end dates, or a deadline.
3. **Milestones (`Monthly/Milestones/*.md`)** — Monthly checkpoints linked to a goal (or standalone). If a milestone doesn't set its own color, it inherits its goal's color.
4. **Tasks (`Tasks/*.md`)** — Concrete things to get done on a specific date, time, or deadline. Tasks can link to a goal and/or a milestone.
5. **Periods (`2027`, `2027-01`, `2027-W01`)** — Year, month, and week pages where you can write a focus and reflection notes. When a period ends, `Maintenance` / `Progress` freezes a snapshot of how many tasks and milestones were completed.

### The 4 Main Tabs
- **Calendar** — Your home base. Supports **Year**, **Month**, **Week**, and **Day** views. If you leave the app for more than 10 minutes, it automatically brings you back to the Calendar on your next visit (unless you're in the middle of editing something).
- **Plans** — Browse and manage your Workspaces, Goals, Milestones, and Tasks in structured lists.
- **Progress** — See how your goals, milestones, and closed periods are actually tracking over time.
- **About** — Houses the built-in **Guide**, **Data & Backups** (ZIP export/import + folder linking), **Archive**, and **Files** (an in-app viewer for the underlying Markdown files).

---

## How to Get the Best Out of It

- **Keep Workspaces focused:** Don't dump every single part of your life into one workspace. Having 2–3 clear workspaces keeps your Calendar color-coded and readable.
- **Link Tasks -> Milestones -> Goals:** You *can* create standalone tasks, but linking them lets the app automatically roll up completion state and keep your Progress view meaningful.
- **Use Folder Sync (Optional, Super Useful):** In **About -> Data**, you can link a folder on your device via Android's Storage Access Framework (SAF). Because every item is stored as a `.md` file with YAML front-matter, you can open or edit your planner folder in **Obsidian**, a text editor, or sync it with Syncthing/Drive—and the app will sync changes both ways.
- **Export a ZIP Backup Occasionally:** Even though everything lives offline in Room + local Markdown files, **Data -> Backups** lets you export a full ZIP snapshot of your workspaces anytime.
- **Turn on Reminders:** Grant notification permission (`POST_NOTIFICATIONS`) if you want daily check-in reminders and timed task alerts.

---

## Core Architecture (Under the Hood)

I kept the codebase intentionally straightforward—no heavy DI frameworks, no over-engineered layers.

```text
app/src/main/java/com/agon/app/
├── PlannerApp.kt          # Application class + manual DI (AppContainer)
├── MainActivity.kt        # Single-activity Compose host, adaptive NavBar/NavRail & NavHost
├── domain/                # Pure Kotlin models, period math, progress & activity indexing
│   ├── Models.kt          # Workspace, Goal, Milestone, Task, Period, SyncRecord, Bundle
│   ├── Progress.kt        # Parent completion normalization & period closing snapshots
│   └── Activities.kt      # Daily activity indexing & color inheritance
├── data/                  # Persistence, settings & backups
│   ├── db/PlannerDb.kt    # Room database + PlannerDao + LocalDate/Time/YearMonth converters
│   ├── PlannerRepository.kt
│   ├── BackupService.kt   # ZIP export/import & local backup management
│   └── Settings.kt        # Theme (Light/Dark), first day of week, reminder & sync prefs
├── sync/                  # Two-way Markdown engine
│   ├── SyncEngine.kt      # Pull/push three-way merge using SyncRecord hashes & timestamps
│   ├── SyncCoordinator.kt # Coordinates local internal storage + optional SAF folder
│   ├── FileStore.kt       # LocalFileStore (app files/planner)
│   ├── SafFileStore.kt    # Android Storage Access Framework store
│   └── MarkdownDoc.kt / MarkdownCodec.kt / WorkspaceMarkdown.kt
├── reminders/
│   └── Reminders.kt       # WorkManager daily, timed & retry-sync workers
└── ui/
    ├── PlannerViewModel.kt # Exposes PlanState, CalendarState, workspaces & snackbar messages
    ├── calendar/          # Year / Month / Week / Day screens
    ├── plans/             # PlansScreen, DetailScreen, WorkspacesScreen
    ├── progress/          # ProgressScreen
    ├── edit/              # EditorScreen
    ├── about/             # AboutScreen, DataScreens, Files, Archive, Guide
    ├── components/        # Reusable cards, item actions & dialogs
    └── theme/             # Material 3 Light/Dark color schemes, shapes & typography
```

### Key Architectural Decisions
1. **Manual Dependency Graph (`AppContainer`):** Instead of Hilt/Dagger, `PlannerApp` initializes one `AppContainer` holding `Settings`, `PlannerDb`, `LocalFileStore`, `SyncEngine`, `SyncCoordinator`, `PlannerRepository`, and `BackupService`. It's easy to trace and fast to build.
2. **Room + Plain Markdown (Two-Way Sync):** Room (`planner.db`) powers fast reactive UI queries via Kotlin `Flow`s. Meanwhile, `SyncEngine` keeps a `SyncRecord` table (storing `(store, path, hash, stamp, content)`) so it can do safe three-way merges:
   - Edited in the app -> written out to `.md`.
   - Edited in an external editor -> pulled into Room.
   - Edited in both places -> never silently overwritten; a copy is saved in `Archive/Conflicts`.
   - Even if the SQLite database is wiped, `AppContainer.start()` can rebuild every workspace from the local Markdown copy on disk.
3. **Adaptive Compose Navigation:** `PlannerRoot` switches between a bottom `NavigationBar` on phones and a `NavigationRail` on screens `>= 640dp` wide.
4. **Automated Cloud Builds:** GitHub Actions (`.github/workflows/build.yml`) compiles `assembleDebug` on JDK 17 + Android SDK 36 and attaches `app-debug.apk` directly to GitHub Releases.

---

## Building From Source

If you want to build it yourself:
- **JDK:** 17
- **Android SDK:** Compile & Target SDK `36`, Min SDK `24`, Build Tools `36.0.0`
- **Gradle:** `8.11.1` (AGP `8.10.1`, Kotlin `2.2.21`)

```bash
# In a Linux/macOS/CI environment with ANDROID_HOME set:
rm -f local.properties
gradle assembleDebug
```

---

## Maker

Made by **Ali Hammad** ([@alihammad-exe](https://github.com/alihammad-exe)).  
If you find a bug, have an idea, or want to fork it and make it your own, feel free to open an issue or pull request!
