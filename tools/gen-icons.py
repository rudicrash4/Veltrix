#!/usr/bin/env python3
"""Writes the app's line icons as VectorDrawables. One 24x24 grid, 1.8 stroke, round caps."""
import pathlib

def circle(x, y, r):
    return f"M{x-r},{y}a{r},{r} 0 1,0 {2*r},0a{r},{r} 0 1,0 {-2*r},0"

def box(x, y, w, h, r):
    return (f"M{x+r},{y}h{w-2*r}a{r},{r} 0 0,1 {r},{r}v{h-2*r}a{r},{r} 0 0,1 {-r},{r}"
            f"h{-(w-2*r)}a{r},{r} 0 0,1 {-r},{-r}v{-(h-2*r)}a{r},{r} 0 0,1 {r},{-r}z")

ICONS = {
    "bluetooth": "M7,7.5l10,9l-5,4.500V3l5,4.500l-10,9",
    "wifi": "M3,9.500a13,13 0 0,1 18,0M6,13a8.500,8.500 0 0,1 12,0M9,16.400a4.200,4.200 0 0,1 6,0M12,19.600v0.100",
    "usb": "M12,3v15M9.500,5.500L12,3l2.500,2.500M7,9v3l5,3M17,8v3l-5,3" + circle(12, 20, 1.8) + circle(7, 7.8, 1.2) + box(16, 5.8, 2, 2, 0.4),
    "phone": box(7, 2.5, 10, 19, 2.5) + "M10.500,18.500h3",
    "laptop": box(5, 5, 14, 10, 1.5) + "M2.500,18.500h19",
    "target": "M12,3l7,3v5c0,5 -3,8.500 -7,10c-4,-1.500 -7,-5 -7,-10V6zM9,12l2,2l4,-4",
    "settings": "M4,7h9M17,7h3M4,17h3M11,17h9" + circle(15, 7, 2) + circle(9, 17, 2),
    "info": circle(12, 12, 9) + "M12,11v5.500M12,7.500v0.100",
    "mouse": box(6.5, 2.5, 11, 19, 5.5) + "M12,6.500v4",
    "keyboard": box(2.5, 6, 19, 12, 2) + "M6,9.500h0.100M9,9.500h0.100M12,9.500h0.100M15,9.500h0.100M18,9.500h0.100M6,12.500h0.100M18,12.500h0.100M9,12.500h0.100M12,12.500h0.100M15,12.500h0.100M8,15h8",
    "combo": box(2.5, 5, 19, 14, 2) + "M14,5v14M5.500,9h0.100M8.500,9h0.100M11.500,9h0.100M5.500,12h0.100M8.500,12h0.100M11.500,12h0.100M5.500,15.500h6M14,15.500h7.500",
    "bolt": "M13,2.500L5,13.500h6l-1,8l8,-11h-6z",
    "screen": box(3, 4, 18, 13, 2) + "M8.500,21h7M12,17v4",
    "files": "M13,3H7a2,2 0 0,0 -2,2v14a2,2 0 0,0 2,2h10a2,2 0 0,0 2,-2V9zM13,3v6h6",
    "power": "M12,3v8M7,6.300a8,8 0 1,0 10,0",
    "back": "M19,12H5M11,6l-6,6l6,6",
    "home": "M4,11l8,-7l8,7M6,10v10h12V10",
    "recents": box(5, 5, 14, 14, 2.5),
    "bell": "M6,17V11a6,6 0 0,1 12,0v6M4,17h16M10,20.500h4",
    "sliders": "M6,4v6M6,14v6M12,4v11M12,19v1M18,4v2M18,10v10" + circle(6, 12, 2) + circle(12, 17, 2) + circle(18, 8, 2),
    "play": "M5,5l8,7l-8,7zM16,5v14M20,5v14",
    "previous": "M18,6l-9,6l9,6zM6,6v12",
    "next": "M6,6l9,6l-9,6zM18,6v12",
    "volume_down": "M4,9.500h3.500L12,6v12l-4.500,-3.500H4zM15.500,12h5",
    "volume_up": "M4,9.500h3.500L12,6v12l-4.500,-3.500H4zM15.500,12h6M18.500,9v6",
    "mute": "M4,9.500h3.500L12,6v12l-4.500,-3.500H4zM15.500,9.500l5,5M20.500,9.500l-5,5",
    "rotate": "M19.500,12a7.500,7.500 0 1,1 -2.400,-5.500M19.500,3.500v4.500H15",
    "backspace": "M9,5h10a2,2 0 0,1 2,2v10a2,2 0 0,1 -2,2H9l-6,-7zM11,9l6,6M17,9l-6,6",
    "enter": "M19,5v6a3,3 0 0,1 -3,3H5M9,10l-4,4l4,4",
    "shift": "M12,3.500l8,9h-4.500V20h-7v-7.500H4z",
    "up": "M12,19V5M6,11l6,-6l6,6",
    "down": "M12,5v14M6,13l6,6l6,-6",
    "left": "M19,12H5M11,6l-6,6l6,6",
    "right": "M5,12h14M13,6l6,6l-6,6",
    "meta": box(4, 4, 7, 7, 1.2) + box(13, 4, 7, 7, 1.2) + box(4, 13, 7, 7, 1.2) + box(13, 13, 7, 7, 1.2),
    "menu": box(5, 3.5, 14, 17, 2) + "M8.500,8h7M8.500,12h7M8.500,16h7",
    "search": circle(10.5, 10.5, 6.5) + "M15.500,15.500L21,21",
    "qr": box(3, 3, 7, 7, 1) + box(14, 3, 7, 7, 1) + box(3, 14, 7, 7, 1) + "M14,14h3v3h-3zM20,14v0.100M20,18v3h-3M14,21v0.100",
    "check": "M4.500,12.500l5,5l10,-11",
    "close": "M6,6l12,12M18,6L6,18",
    "trash": "M4,7h16M9,7V4h6v3M6,7l1,13h10l1,-13M10,11v5M14,11v5",
    "plus": "M12,5v14M5,12h14",
    "send": "M3.500,11.500L21,3l-7,18l-3,-7.500zM11,13.500L21,3",
    "clipboard": box(5, 5, 14, 16, 2) + box(9, 3, 6, 4, 1) + "M9,12h6M9,16h4",
    "touch": "M9,11V5.500a1.500,1.500 0 0,1 3,0V11l5.500,1.200a2,2 0 0,1 1.500,2.200L18,21H10.500L6,15.500a1.600,1.600 0 0,1 2.300,-2.200L9,14",
    "quality": box(3, 5, 18, 14, 2.5) + "M7,9v6M7,12h3M10,9v6M13.500,9v6h1.500a3,3 0 0,0 0,-6z",
}

out = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/res/drawable"
for name, path in ICONS.items():
    (out / f"ic_{name}.xml").write_text(
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">\n'
        f'    <path android:pathData="{path}"\n'
        '        android:strokeColor="#FFFFFFFF" android:strokeWidth="1.8"\n'
        '        android:strokeLineCap="round" android:strokeLineJoin="round" />\n'
        '</vector>\n')
print(len(ICONS), "icons")
