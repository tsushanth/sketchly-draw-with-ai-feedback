# What is on Google Play

Newest first.


## 2026-12-26 Android 1.0.12 (16): production completed 100% (daily sketch idea)
- Source: origin/main `0b275f4` (squash of PR #49, including the owner-approved offer text "...turn it off from the ⋮ menu."), built from main with build-slot (kit isolation), `:app:testDebugUnitTest :app:bundleRelease`, no minify.
- Play edit `03315663604989087829`, notes "Improvements and fixes.". Read back: production = 16 only, completed. Previous: 1.0.11 (15). Rollback: ship 17 from a revert.
- Contents: daily sketch idea notice ("Time to sketch" / "Five minutes, then get feedback on it."), offer card after the first AI feedback, permission only from the offer or the ⋮ menu switch "Daily sketch idea" + "Reminder time"; never at launch.
- S22 prtest (release `.prtest` build with -PdailySketchTestSeconds=60, a phone-test-only alarm delay that the bundle task refuses): no ask at launch; menu switch on -> prompt -> Allow -> notice fired with the app in the background (channel daily_sketch, vis PRIVATE); tap opened Practice Canvas; switch off removed the alarm; fresh install, drawing + Get feedback -> offer card -> Remind me -> Allow -> alarm armed, card gone. (Pixel 9 run: the alarm was held back by Adaptive Battery Saver until the app came to the front; that is the phone's setting, not the app.)
- Privacy: kreative-koala-legal #332, live.
