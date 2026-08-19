# Mouse Focus Bridge

คู่มือติดตั้งและใช้งานฉบับเต็มอยู่ที่ [`../README.md`](../README.md)

Experimental Android TV accessibility service for a Bluetooth mouse.

The service captures mouse motion only while MonoMax (`com.doonung.dtv`) or
YouTube TV (`com.google.android.youtube.tv`) is the active package. Other apps
keep Android's normal mouse behavior.

Controls:

- Hover: focus the smallest focusable/clickable accessibility node under the pointer.
- Primary click: accessibility click, then gesture-tap fallback.
- Wheel: move focus vertically.
- Middle click: toggle the wheel between vertical and horizontal focus movement.
- Secondary click: Android Back.

This is an experiment for focus-only Android TV interfaces. Some applications
may expose focusable nodes without accepting accessibility click actions.

Version 0.2 emits a scoped `SHELL_KEY` log request when an app refuses an
accessibility click or focus search. The optional ADB-shell helper validates
that MonoMax or YouTube TV is foreground before injecting the requested D-pad
key. The helper is not started by the APK and does not survive a reboot.

Version 0.3 treats YouTube TV as an opaque full-screen SurfaceView. Pointer
movement is converted to directional D-pad requests, the wheel navigates the
current axis, and primary click requests D-pad center. MonoMax keeps direct
hover-to-node focus behavior.

Version 0.4 reduces YouTube pointer event frequency and caches the helper's
foreground check for one second, preventing a YouTube event backlog from
delaying later MonoMax clicks.
