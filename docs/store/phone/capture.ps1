# Takes the raw phone screenshots for the store pictures. render.mjs adds the titles.
#
# Needs: a running emulator of 1080 x 2424 pixels at 420 dpi, and the debug build
# of the phone app on it (gradlew :mobile:assembleDebug, then adb install).
# The tap positions are for that screen size.
# Usage, from the repo root: powershell -File docs/store/phone/capture.ps1
$ErrorActionPreference = "Stop"
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$raw = Join-Path $here "raw"
$prefs = Join-Path $env:TEMP "cronorep-sample-prefs.xml"

function Send-Tap($x, $y, $wait = 2) { & $adb shell input tap $x $y | Out-Null; Start-Sleep -Seconds $wait }
function Save-Shot($name) {
    & $adb shell screencap -p /sdcard/cronorep-shot.png | Out-Null
    & $adb pull /sdcard/cronorep-shot.png (Join-Path $raw "$name.png") | Out-Null
}
# Puts the sample data in the app and starts it again.
function Start-AppWith($prefArgs) {
    & $adb shell am force-stop com.cronorep | Out-Null
    python (Join-Path $here "sample-prefs.py") @prefArgs | Out-File -Encoding ascii $prefs
    & $adb push $prefs /data/local/tmp/cronorep.xml | Out-Null
    & $adb shell "run-as com.cronorep sh -c 'mkdir -p shared_prefs && cp /data/local/tmp/cronorep.xml shared_prefs/cronorep.xml'"
    & $adb shell am start -n com.cronorep/com.cronorep.mobile.MainActivity | Out-Null
    Start-Sleep -Seconds 5
}

# A clean status bar: 10:00, full battery and signal, no notification icons.
& $adb shell settings put global sysui_demo_allowed 1 | Out-Null
& $adb shell am broadcast -a com.android.systemui.demo -e command enter | Out-Null
& $adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 1000 | Out-Null
& $adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false | Out-Null
& $adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false | Out-Null
& $adb shell am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4 -e fully true | Out-Null
& $adb shell am broadcast -a com.android.systemui.demo -e command network -e mobile show -e datatype none -e level 4 -e fully true | Out-Null

# 1: the rest runs. Some seconds after the tap the time is near 1:24.
Start-AppWith @("--active")
Send-Tap 540 1300 6
Save-Shot "rest"

# 2: the rest is over. The rest time is 10 seconds, so GO shows soon.
Start-AppWith @("--active", "--rest", "10")
Send-Tap 540 1300 12
Save-Shot "go"

# 3 to 6: the pages. No open workout, so the stats page starts with the week.
Start-AppWith @()
Send-Tap 95 158
Save-Shot "stats"
Send-Tap 905 925
Save-Shot "export"
& $adb shell input keyevent 4 | Out-Null
& $adb shell input keyevent 4 | Out-Null
Start-Sleep -Seconds 1
Send-Tap 985 158
Save-Shot "settings"
Send-Tap 540 1418
Save-Shot "plan"

& $adb shell am broadcast -a com.android.systemui.demo -e command exit | Out-Null
& $adb shell rm -f /sdcard/cronorep-shot.png /data/local/tmp/cronorep.xml
Get-ChildItem $raw | Select-Object Name, Length
