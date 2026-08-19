# Connect Mouse to Google TV Streamer 4K

โปรเจกต์ทดลองสำหรับใช้เมาส์ Bluetooth/2.4 GHz เพียงตัวเดียวควบคุมแอป Android TV ที่ออกแบบมารับเฉพาะรีโมต D-pad โดยทดสอบกับ **Google TV Streamer (4K), Android TV OS 14**

สถานะที่ทดสอบแล้ว:

- **JioSphere** — ใช้ pointer, click, scroll และพิมพ์ด้วย LeanKeyboard ได้ตามปกติ
- **MonoMax** — ชี้เมาส์เพื่อย้าย focus และคลิกเมนู navigation/โปสเตอร์ได้
- **YouTube TV** — ใช้การเลื่อนเมาส์แบบ directional focus แล้วคลิกเพื่อเลือกได้
- **LeanKeyboard** — คลิกตัวอักษรด้วยเมาส์ได้ในแอปที่เรียก system IME

> โปรเจกต์นี้ไม่ต้อง root, ไม่ปลด bootloader และไม่แก้ system partition

## ทำไมต้องมี Bridge

Android TV มี UI สองแบบที่หน้าตาเหมือนกดได้ แต่รับ input ต่างกัน:

- UI แบบ touch/click เช่น browser รับ mouse click ตามพิกัดโดยตรง
- UI แบบ Leanback/focus รับเฉพาะ D-pad และ `DPAD_CENTER`

จากการตรวจ UI ของ MonoMax พบว่าการ์ดหนังเป็น `clickable=true` แต่เมนูด้านซ้ายเป็น `focusable=true, clickable=false` ส่วน YouTube TV เปิดเผย UI ทั้งหน้าเป็น `SurfaceView` เดียว จึงหา node ใต้ cursor ไม่ได้

Mouse Focus Bridge จึงใช้สองส่วนร่วมกัน:

1. APK Accessibility Service รับ motion event จากเมาส์และจัดการ focus
2. shell helper ที่เริ่มผ่าน ADB ส่ง D-pad เฉพาะเมื่อ MonoMax หรือ YouTube TV อยู่ foreground

## สิ่งที่ต้องมี

- Google TV/Android TV ที่ใช้ Android 14 (API 34)
- เมาส์ Bluetooth หรือเมาส์ 2.4 GHz ที่ Android มองเห็นเป็น mouse input
- คอมพิวเตอร์ที่มี Android Platform Tools (`adb`)
- เปิด Developer options และ Wireless debugging บน Google TV
- อุปกรณ์ทั้งสองอยู่เครือข่ายเดียวกัน

ไฟล์สำคัญ:

- APK พร้อมติดตั้ง: [`mouse-focus-bridge-debug.apk`](mouse-focus-bridge/output/mouse-focus-bridge-debug.apk)
- shell helper: [`mouse-focus-shell-helper.sh`](mouse-focus-bridge/mouse-focus-shell-helper.sh)
- source code: [`mouse-focus-bridge/src`](mouse-focus-bridge/src)

## 1. จับคู่และเชื่อม ADB

บน Google TV เปิด:

`Settings → System → Developer options → Wireless debugging → Pair device with pairing code`

รันคำสั่งโดยใช้ IP, pairing port และรหัสที่กำลังแสดงบนหน้าจอ:

```powershell
adb pair TV_IP:PAIRING_PORT PAIRING_CODE
```

จากหน้า Wireless debugging หลัก ดู **IP address & port** สำหรับ connection ซึ่งมักไม่ใช่ pairing port แล้วเชื่อมต่อ:

```powershell
adb connect TV_IP:ADB_PORT
adb devices -l
```

อุปกรณ์ต้องแสดงสถานะ `device` ไม่ใช่ `offline` หรือ `unauthorized`

> Pairing code และ pairing port เป็นค่าชั่วคราว อย่านำค่าจากตัวอย่างไปใช้

## 2. สำรองค่าก่อนติดตั้ง

```powershell
adb shell settings get secure enabled_accessibility_services
adb shell settings get secure accessibility_enabled
adb shell settings get secure default_input_method
```

เก็บ output เดิมไว้สำหรับ rollback และอย่าเขียนทับ `enabled_accessibility_services` โดยไม่รักษา service เดิม

## 3. ติดตั้ง APK

รันจาก root ของ repository:

```powershell
adb install -r .\mouse-focus-bridge\output\mouse-focus-bridge-debug.apk
```

เปิด restricted settings ของ Bridge ที่ sideload ผ่าน ADB:

```powershell
adb shell appops set com.local.mousefocusbridge ACCESS_RESTRICTED_SETTINGS allow
```

## 4. เปิด Accessibility Service โดยรักษา service เดิม

วิธีที่แนะนำคือลองเปิดจากหน้า Accessibility ของ Google TV ก่อน หาก UI ยังเปิดไม่ได้ ให้ใช้ PowerShell ชุดนี้ ซึ่งจะต่อท้าย component ใหม่และไม่ลบ service เดิม:

```powershell
$bridge = 'com.local.mousefocusbridge/.MouseFocusService'
$existing = ((adb shell settings get secure enabled_accessibility_services) -join '').Trim()

if ([string]::IsNullOrWhiteSpace($existing) -or $existing -eq 'null') {
    $updated = $bridge
} elseif (($existing -split ':') -contains $bridge) {
    $updated = $existing
} else {
    $updated = "$existing`:$bridge"
}

adb shell settings put secure enabled_accessibility_services $updated
adb shell settings put secure accessibility_enabled 1
```

ตรวจสอบ:

```powershell
adb shell settings get secure enabled_accessibility_services
adb shell dumpsys accessibility
```

ควรเห็น `com.local.mousefocusbridge/.MouseFocusService` ใน Enabled/Bound services และ `Crashed services` ควรว่าง

## 5. ติดตั้งและเริ่ม shell helper

```powershell
adb push .\mouse-focus-bridge\mouse-focus-shell-helper.sh /data/local/tmp/mouse-focus-shell-helper.sh
adb shell chmod 755 /data/local/tmp/mouse-focus-shell-helper.sh
adb shell "nohup sh /data/local/tmp/mouse-focus-shell-helper.sh >/data/local/tmp/mouse-focus-shell-helper.log 2>&1 </dev/null &"
```

ตรวจว่า helper ทำงาน:

```powershell
adb shell "ps -A -o PID,ARGS | grep -E 'mouse-focus-shell-helper|MouseFocusBridge:I' | grep -v grep"
adb shell cat /data/local/tmp/mouse-focus-shell-helper.log
```

หนึ่ง helper จะเห็นเป็น pipeline ประมาณสาม process: parent `sh`, `logcat` และ child `sh` หากเห็นหลายชุด ให้หยุด PID ที่ตรวจแล้วว่าเป็น pipeline เดิมก่อนเริ่มใหม่

helper ไม่ root และไม่ survive การ reboot หลังเปิดเครื่องใหม่ต้องรันขั้นตอนเริ่ม helper อีกครั้ง

## 6. วิธีใช้เมาส์

### MonoMax

- เลื่อน pointer ไปเหนือเมนูหรือโปสเตอร์เพื่อย้าย focus
- คลิกซ้ายเพื่อเลือก
- หมุนล้อเพื่อเลื่อน focus ขึ้น/ลง
- กดล้อกลางเพื่อสลับล้อเป็นซ้าย/ขวา
- คลิกขวาเพื่อ Back

MonoMax รองรับการชี้ตำแหน่งค่อนข้างตรง เพราะ UI เปิดเผย accessibility nodes ของแต่ละรายการ

### YouTube TV

YouTube ใช้ `SurfaceView` เต็มจอ จึงไม่สามารถคลิกตามตำแหน่ง pointer แบบ browser ได้ ให้ดูกรอบ highlight เป็นหลัก:

- เลื่อนเมาส์ไปทางซ้าย/ขวา/ขึ้น/ลง เพื่อขยับ highlight ทีละตำแหน่ง
- คลิกซ้ายเพื่อเลือกตำแหน่งที่ highlight อยู่
- หมุนล้อเพื่อขึ้น/ลง
- กดล้อกลางเพื่อสลับล้อเป็นซ้าย/ขวา
- คลิกขวาเพื่อ Back

แป้นค้นหาของ YouTube เป็นแป้นที่ฝังอยู่ในแอป ไม่ใช่ system IME ดังนั้น LeanKeyboard/Gboard setting จะไม่เปลี่ยนแป้นนี้ ภาษาแป้นจะตามการตั้งค่าของ YouTube/ระบบ

### แอปอื่น

Bridge ดัก mouse motion เฉพาะแพ็กเกจเหล่านี้:

- `com.doonung.dtv` — MonoMax
- `com.google.android.youtube.tv` — YouTube TV

JioSphere และแอปอื่นยังใช้ native mouse behavior ตามปกติ

## 7. ตั้ง LeanKeyboard เป็น default IME (ตัวเลือก)

ตรวจ component จริงในเครื่องก่อน:

```powershell
adb shell ime list -s
```

component ที่พบในการทดสอบคือ:

```text
org.liskovsoft.androidtv.rukeyboard/com.liskovsoft.leankeyboard.ime.LeanbackImeService
```

ตั้งค่าโดยใช้ component ที่ได้จากเครื่องของคุณ:

```powershell
adb shell ime enable org.liskovsoft.androidtv.rukeyboard/com.liskovsoft.leankeyboard.ime.LeanbackImeService
adb shell ime set org.liskovsoft.androidtv.rukeyboard/com.liskovsoft.leankeyboard.ime.LeanbackImeService
adb shell settings get secure default_input_method
```

## 8. หยุดและ rollback

### หยุด helper

ดู PID ก่อน:

```powershell
adb shell "ps -A -o PID,ARGS | grep -E 'mouse-focus-shell-helper|MouseFocusBridge:I' | grep -v grep"
```

จากนั้น kill **เฉพาะ PID ที่ตรวจแล้วว่าเป็น helper pipeline**:

```powershell
adb shell kill PID1 PID2 PID3
```

หรือ reboot Google TV เพื่อหยุด helper ทั้งชุด

### นำ Bridge ออกจาก Accessibility list โดยรักษา service อื่น

```powershell
$bridge = 'com.local.mousefocusbridge/.MouseFocusService'
$existing = ((adb shell settings get secure enabled_accessibility_services) -join '').Trim()
$remaining = @($existing -split ':' | Where-Object { $_ -and $_ -ne $bridge })

if ($remaining.Count -eq 0) {
    adb shell settings delete secure enabled_accessibility_services
    adb shell settings put secure accessibility_enabled 0
} else {
    adb shell settings put secure enabled_accessibility_services ($remaining -join ':')
}

adb shell appops set com.local.mousefocusbridge ACCESS_RESTRICTED_SETTINGS deny
```

ถอน APK หลังนำ component ออกจาก Accessibility แล้ว:

```powershell
adb uninstall com.local.mousefocusbridge
```

## Build จาก source

ต้องมี Java 17 และ Android SDK packages:

- `platforms;android-34`
- `build-tools;36.0.0`

วาง SDK ไว้ที่ `android-sdk` ใน root ของ repository แล้วรัน:

```powershell
.\mouse-focus-bridge\build.ps1
```

APK ที่เซ็นแบบ debug จะอยู่ที่:

```text
mouse-focus-bridge/output/mouse-focus-bridge-debug.apk
```

## ข้อควรระวัง

- Accessibility Service สามารถอ่าน UI, เปลี่ยน focus และสั่ง click ได้ เปิดเฉพาะ APK ที่คุณ build/ตรวจสอบเอง
- helper ทำงานด้วยสิทธิ์ ADB shell และสามารถส่ง input events ได้
- source นี้เป็น prototype ที่ทดสอบกับอุปกรณ์/แอปข้างต้น ไม่รับประกันว่า UI เวอร์ชันใหม่จะมีโครงสร้างเหมือนเดิม
- อย่าเผยแพร่ pairing code, IP ภายในบ้าน, ADB keys, debug keystore หรือภาพหน้าจอที่มีข้อมูลส่วนตัว
