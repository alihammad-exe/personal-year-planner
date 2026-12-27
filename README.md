<div align="center">

# Year Planner

<p>
  <a href="https://github.com/alihammad-exe/personal-year-planner/releases/latest">
    <img src="https://img.shields.io/badge/RELEASE-v1.0.5-0078D4?style=for-the-badge" alt="Release v1.0.5" />
  </a>
  <img src="https://img.shields.io/badge/ANDROID-7.0%2B%20(API%2024%2B)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 7.0+" />
  <img src="https://img.shields.io/badge/KOTLIN-JETPACK%20COMPOSE-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin Jetpack Compose" />
  <img src="https://img.shields.io/badge/STORAGE-OFFLINE%20%2B%20MARKDOWN-2E7D32?style=for-the-badge&logo=markdown&logoColor=white" alt="Offline-First + Markdown" />
  <a href="LICENSE">
    <img src="https://img.shields.io/badge/LICENSE-MIT-65A30D?style=for-the-badge" alt="MIT License" />
  </a>
</p>

<p>
  <a href="https://github.com/alihammad-exe/personal-year-planner/releases/latest">
    <img src="https://img.shields.io/badge/APK-Download%20Latest-1B5E20?style=for-the-badge&logo=android&logoColor=white" alt="Download Latest APK" />
  </a>
  <a href="https://alihammad-exe.github.io/">
    <img src="https://img.shields.io/badge/MAKER-Ali%20Hammad-111827?style=for-the-badge" alt="Maker: Ali Hammad" />
  </a>
</p>

<p>
  An offline-first Android year planner built with Kotlin and Jetpack Compose — designed around plain Markdown files you actually own.
</p>

</div>

---

Hey! I'm **[Ali Hammad](https://alihammad-exe.github.io/)**, and this is **Year Planner** (`com.agon.app`).

Most planner apps either try to do way too much or lock all your data inside a proprietary cloud database. I wanted something calm, fast, and structured around how a real year actually unfolds: **big annual goals -> monthly milestones -> daily tasks**, with everything backed by plain Markdown files right on your phone.

---

## App Preview

<div align="center">
  <table>
    <tr>
      <td align="center">
        <img src="docs/screenshots/calendar-light.jpg" width="210" alt="Calendar Light Theme" /><br />
        <sub><b>Calendar (Light — Calm)</b></sub>
      </td>
      <td align="center">
        <img src="docs/screenshots/calendar-dark.jpg" width="210" alt="Calendar Dark Theme" /><br />
        <sub><b>Calendar (Dark — Midnight)</b></sub>
      </td>
      <td align="center">
        <img src="docs/screenshots/plans.jpg" width="210" alt="Plans Tab" /><br />
        <sub><b>Plans & Twelve Months</b></sub>
      </td>
    </tr>
    <tr>
      <td align="center">
        <img src="docs/screenshots/progress.jpg" width="210" alt="Progress Tab" /><br />
        <sub><b>Progress & History</b></sub>
      </td>
      <td align="center">
        <img src="docs/screenshots/about.jpg" width="210" alt="About & Data Tab" /><br />
        <sub><b>About, Sync & Backups</b></sub>
      </td>
      <td align="center">
        <sub><b>100% Offline-First</b><br />No ads. No accounts.<br />Your plans stay on your device as Markdown files.</sub>
      </td>
    </tr>
  </table>
</div>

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

| Tab | What It Does | Preview |
| :--- | :--- | :---: |
| **Calendar** | Your home base with **Year**, **Month**, **Week**, and **Day** views. If you leave the app for more than 10 minutes, it automatically brings you back to the Calendar on your next visit (unless you're mid-edit). | <img src="docs/screenshots/calendar-dark.jpg" width="120" alt="Calendar" /> |
| **Plans** | Browse and manage your Workspaces, Goals, Milestones, and Tasks, plus jump across the twelve-month overview. | <img src="docs/screenshots/plans.jpg" width="120" alt="Plans" /> |
| **Progress** | Track completion percentages, overdue counts, the last eight weeks bar chart, and frozen end-of-period history. | <img src="docs/screenshots/progress.jpg" width="120" alt="Progress" /> |
| **About** | Switch between **Light – Calm** and **Dark – Midnight**, set Monday/Sunday week start, toggle daily reminders, and open **Data & backups**, **Markdown files**, **Archive**, or **Workspaces**. | <img src="docs/screenshots/about.jpg" width="120" alt="About" /> |

---

## How to Get the Best Out of It

- **Keep Workspaces focused:** Don't dump every single part of your life into one workspace. Having 2–3 clear workspaces keeps your Calendar color-coded and readable.
- **Link Tasks -> Milestones -> Goals:** You *can* create standalone tasks, but linking them lets the app automatically roll up completion state and keep your Progress view meaningful.
- **Use Folder Sync (Optional, Super Useful):** In **About -> Data and backups**, you can link a folder on your device via Android's Storage Access Framework (SAF). Because every item is stored as a `.md` file with YAML front-matter, you can open or edit your planner folder in **Obsidian**, a text editor, or sync it with Syncthing/Drive—and the app will sync changes both ways.
- **Export a ZIP Backup Occasionally:** Even though everything lives offline in Room + local Markdown files, **Data and backups** lets you export a full ZIP snapshot of your workspaces anytime.
- **Turn on Reminders:** Grant notification permission (`POST_NOTIFICATIONS`) if you want daily summary reminders and timed task alerts.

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

## Maker & License

Made by **[Ali Hammad](https://alihammad-exe.github.io/)** ([@alihammad-exe](https://github.com/alihammad-exe)).  
If you find a bug, have an idea, or want to fork it and make it your own, feel free to open an issue or pull request!

Licensed under the [MIT License](LICENSE).
