# Shift Alarm

Android app (8.1+): reads your row from a picture of the shift table, shows it
on a calendar, and sets an alarm on each shift day at the time you chose for
that colour.

## Get the APK

**GitHub (nothing to install on your computer):** create a repository, upload the
contents of this folder (including the hidden `.github` folder), open the
**Actions** tab, wait for "Build APK", and download `ShiftAlarm-apk`.

**Android Studio:** open this folder, then Build > Build APK(s).

## Use

1. Import schedule picture, check the month, tap your name, Save.
2. Set an alarm time for each colour. Until you do, that colour is silent.
3. Run "Test alarm in 10 seconds" with the phone locked.
4. Tap any calendar day to correct it.

## Limits

- Needs a straight screenshot with visible grid lines, not a photo of a screen
  or paper. Use the original file: shrunken copies cannot be read.
- Each GitHub build is signed with a new debug key, so uninstall the old app
  before installing a newer build (your shifts and times are lost).
- The month and your name are chosen by hand; no text is read from the picture.
- Text in cells (such as "11д") is ignored, only the colour counts.
- Alarms are on the shift's own date. A time meant for the previous evening is
  not supported.
- Some phones (Xiaomi, Huawei and others) kill background apps. Allow autostart
  and turn off battery restrictions for this app.
