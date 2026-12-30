# What is on Google Play

Newest first.

## 2026-12-29 Android 1.0.17 (21): production completed 100% (unresponsive-tap fixes)
- Source: origin/main `50f991a` (squash of bump PR #64 on top of #62 (plus #63 in-app updates)); built in a detached worktree at that commit (tree identical), build-slot (kit isolation), `:app:bundleRelease :app:assembleRelease` with exitFeedbackKey, R8/minify unchanged. Unit tests ran on the audit PR (53/53), not re-run for the version-only bump. AAB sha256 `b5758950c081cbe3fe058dc31e5f11a3320fc17fdf4e0e4d6ae6219801251c3c`, upload cert ED:D1:37:83:...:52:F7.
- Play edit `03541044879742049729`, notes "Every button now responds, with a clear message when something can't be done.". Read back: production = 21 only, completed. Previous: 1.0.16 (20). Rollback: fix forward as 22.
- S22 release-config smoke (upload-key universal APK, uninstalled after): cold start, no crash; blank canvas > Get feedback showed "Draw something first, then tap for feedback."; with notifications denied, Daily sketch idea showed "Notifications are off for Sketchly. Turn them on in your phone's Se..." and the switch stayed off.

## 2026-12-27 Android 1.0.16 (20): production completed 100% (Enjoying? No reasons to the server)
- Source: origin/main `f63cf56` (squash of PR #59; worktree detached at main, tree identical), built after RatingKit be20d12 (Yes wait 3 days), build-slot (kit isolation), `:app:testDebugUnitTest :app:bundleRelease --no-build-cache`, no minify: 49 tests, 0 failures. AAB sha256 `6a15045d24bbd4a60351566f5ccb772488943c7eb2bb3ea6b4367f76ae643bf9`, upload cert ED:D1:...:52:F7.
- Play edit `18426167964708741865`, notes "Small fixes and improvements.". Read back: production = 20 only, completed. Previous: 1.0.15 (19, enjoy1227). Rollback: ship 21 from a revert of #59.
- Contents (row 24 feedback coverage, owner approved 2026-12-27): `feedback/ReasonsSink` sends every Enjoying answer also to kreativekoala.llc/api/feedback with text removed (answer, placement, prompt id, fixed reason ids, last action, error code, device tags); the email step is unchanged. No UI change, no new text. No server change.
- Privacy: kreative-koala-legal #367, live (also corrects the old item that said text was sent from 1.0.7).


## 2026-12-26 Android 1.0.14 (18): production completed 100% (save-failed message)
- Source: origin/main `60b47cd` (squash of PR #55; worktree detached at that commit, clean), built with build-slot (kit isolation), clean `:app:bundleRelease`, no minify (as before). AAB sha256 `c8347eceae04f33a4f402ba4aa395cdf93a9eaf78ff8f6151c7b7a9dc1fc06bf`, jar verified (upload key). Unit tests (`:app:testDebugUnitTest`) passed on the PR tree, identical to main.
- Play edit `18151505518701757606`, notes "Improvements and fixes.". Read back: production = 18 only, completed. Previous: 1.0.13 (17). Rollback: ship 19 from a revert.
- Contents: when a drawing save fails (the drawing_save_fail catch from 1.0.13), a toast says "Couldn't save your drawing. Please try again." (owner OK 2026-12-26, status item sketchly-save-failed-msg). Drawing stays on the canvas; cancellation shows nothing. English only (no other languages in the app).
- Pixel 9 test: release `.prtest` (non-debuggable): draw, Get feedback -> Feedback screen, drawing in gallery. Debuggable `.prtest` with its files dir made read-only via run-as: Get feedback -> toast shown, still on the canvas with strokes, no crash. Test package uninstalled.

## 2026-12-26 Android 1.0.13 (17): production completed 100% (failure counters)
- Source: origin/main `a3d2127` (squash of PR #51; SketchlyAndroid tree identical to the built tree), built with build-slot (kit isolation), `:app:testDebugUnitTest :app:bundleRelease`, no minify. AAB sha256 `d2b3edb71abc7ca915612f30cb565d39c0eb9f26bbd24162ceeafc400d468711`, jar verified (upload key).
- Play edit `14742491647354233753`, notes "Reliability improvements.". Read back: production = 17 only, completed. Previous: 1.0.12 (16). Rollback: ship 18 from a revert.
- Contents (owner 2026-12-26 "add the failure counts"): id-free daily step.* counters drawing_save_fail (save throw used to crash; now caught, drawing stays), gallery_drawing_opened / gallery_drawing_open_fail, ai_feedback_fail / ai_feedback_fail_missing, purchase_ok / pending / cancelled / owned / fail_network / fail_other. No new text.
- Pixel 9 prtest (non-debuggable `.prtest` release build): draw, Get feedback (shown), reopen from gallery; server rows step.drawing_started/saved, ai_feedback_shown, gallery_opened and the new step.gallery_drawing_opened, all `.robot.prtest`. Failure paths not triggerable safely on a phone (no way to break save or the on-device model); covered by unit tests.
- Privacy: kreative-koala-legal #338, live.

## 2026-12-26 Android 1.0.12 (16): production completed 100% (daily sketch idea)
- Source: origin/main `0b275f4` (squash of PR #49, including the owner-approved offer text "...turn it off from the ⋮ menu."), built from main with build-slot (kit isolation), `:app:testDebugUnitTest :app:bundleRelease`, no minify.
- Play edit `03315663604989087829`, notes "Improvements and fixes.". Read back: production = 16 only, completed. Previous: 1.0.11 (15). Rollback: ship 17 from a revert.
- Contents: daily sketch idea notice ("Time to sketch" / "Five minutes, then get feedback on it."), offer card after the first AI feedback, permission only from the offer or the ⋮ menu switch "Daily sketch idea" + "Reminder time"; never at launch.
- S22 prtest (release `.prtest` build with -PdailySketchTestSeconds=60, a phone-test-only alarm delay that the bundle task refuses): no ask at launch; menu switch on -> prompt -> Allow -> notice fired with the app in the background (channel daily_sketch, vis PRIVATE); tap opened Practice Canvas; switch off removed the alarm; fresh install, drawing + Get feedback -> offer card -> Remind me -> Allow -> alarm armed, card gone. (Pixel 9 run: the alarm was held back by Adaptive Battery Saver until the app came to the front; that is the phone's setting, not the app.)
- Privacy: kreative-koala-legal #332, live.


| 2026-12-27 | 1.0.15 | 19 | Production completed 100% (edit 04879612899486532166; read back = 19 only; previous 18). Enjoying? waits 3 days after a Yes (was 14; owner 2026-12-27) via RatingKit-Android master be20d12 (#19); no wording change. PR #57; built from a tree identical to main; `:app:testDebugUnitTest :app:bundleRelease` passed, R8 as configured. Release note: "Small fixes and improvements." | c0fc1a8b8c | 04624b9b36ee65ae8b4c22a3cf7ddc7fdbc05299c267c8388bbd5486cef1d805 |