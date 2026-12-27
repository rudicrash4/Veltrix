//! HID report descriptor and report bodies (report id excluded).

/// Combo device: keyboard (id 1), mouse (id 2), consumer control (id 3).
pub const DESCRIPTOR: &[u8] = &[
    // Keyboard: modifiers, reserved, 6 keys
    0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, 0x01,
    0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
    0x95, 0x01, 0x75, 0x08, 0x81, 0x01,
    0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x73, 0x05, 0x07, 0x19, 0x00, 0x29, 0x73, 0x81, 0x00,
    0xC0,
    // Mouse: 3 buttons, padding, relative x/y/wheel, horizontal pan
    0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, 0x85, 0x02, 0x09, 0x01, 0xA1, 0x00,
    0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01, 0x95, 0x03, 0x75, 0x01, 0x81, 0x02,
    0x95, 0x01, 0x75, 0x05, 0x81, 0x01,
    0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38, 0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x03, 0x81, 0x06,
    0x05, 0x0C, 0x0A, 0x38, 0x02, 0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x01, 0x81, 0x06,
    0xC0, 0xC0,
    // Consumer control: one 16-bit usage
    0x05, 0x0C, 0x09, 0x01, 0xA1, 0x01, 0x85, 0x03,
    0x15, 0x00, 0x26, 0xFF, 0x03, 0x19, 0x00, 0x2A, 0xFF, 0x03, 0x75, 0x10, 0x95, 0x01, 0x81, 0x00,
    0xC0,
];

pub fn keyboard(modifiers: u8, usages: &[u8]) -> [u8; 8] {
    let mut r = [0u8; 8];
    r[0] = modifiers;
    for (slot, u) in r[2..].iter_mut().zip(usages) {
        *slot = *u;
    }
    r
}

pub fn mouse(buttons: u8, dx: i32, dy: i32, wheel: i32, pan: i32) -> [u8; 5] {
    let c = |v: i32| v.clamp(-127, 127) as i8 as u8;
    [buttons & 0x07, c(dx), c(dy), c(wheel), c(pan)]
}

pub fn consumer(usage: u16) -> [u8; 2] {
    usage.min(0x3FF).to_le_bytes()
}

const SHIFT: u16 = 0x02 << 8;

/// US layout: (modifiers << 8 | usage), or None if the character cannot be typed.
pub fn char_to_hid(c: char) -> Option<u16> {
    Some(match c {
        'a'..='z' => 0x04 + (c as u16 - 'a' as u16),
        'A'..='Z' => SHIFT | (0x04 + (c as u16 - 'A' as u16)),
        '1'..='9' => 0x1E + (c as u16 - '1' as u16),
        '0' => 0x27,
        '\n' => 0x28,
        '\u{8}' => 0x2A,
        '\t' => 0x2B,
        ' ' => 0x2C,
        _ => {
            const PLAIN: &str = "-=[]\\;'`,./";
            const SHIFTED: &str = "_+{}|:\"~<>?";
            const CODES: [u16; 11] = [0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x33, 0x34, 0x35, 0x36, 0x37, 0x38];
            const DIGITS: &str = "!@#$%^&*()";
            if let Some(i) = PLAIN.find(c) {
                CODES[i]
            } else if let Some(i) = SHIFTED.find(c) {
                SHIFT | CODES[i]
            } else {
                SHIFT | (0x1E + DIGITS.find(c)? as u16)
            }
        }
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn collections_are_balanced() {
        // Walk short items so data bytes equal to 0xA1/0xC0 are not miscounted.
        let (mut i, mut depth, mut top) = (0, 0i32, 0);
        while i < DESCRIPTOR.len() {
            let p = DESCRIPTOR[i];
            let size = [0, 1, 2, 4][(p & 3) as usize];
            if p == 0xA1 {
                depth += 1;
            }
            if p == 0xC0 {
                depth -= 1;
                if depth == 0 {
                    top += 1;
                }
            }
            i += 1 + size;
        }
        assert_eq!((i, depth, top), (DESCRIPTOR.len(), 0, 3));
    }

    #[test]
    fn reports() {
        assert_eq!(keyboard(2, &[4, 5]), [2, 0, 4, 5, 0, 0, 0, 0]);
        assert_eq!(keyboard(0, &[1; 9])[7], 1);
        assert_eq!(mouse(9, 500, -500, 1, -1), [1, 127, 0x81, 1, 0xFF]);
        assert_eq!(consumer(0xCD), [0xCD, 0]);
    }

    #[test]
    fn text() {
        assert_eq!(char_to_hid('a'), Some(4));
        assert_eq!(char_to_hid('A'), Some(0x204));
        assert_eq!(char_to_hid('!'), Some(0x21E));
        assert_eq!(char_to_hid('?'), Some(0x238));
        assert_eq!(char_to_hid('é'), None);
    }
}
