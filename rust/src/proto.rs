//! Wire framing and validation (docs/WIRE_PROTOCOL.md).

pub const VERSION: u8 = 1;
/// version + type + seq
pub const HEADER: usize = 6;
pub const MAX_VIDEO_FRAME: usize = 4_194_304;

struct R<'a>(&'a [u8]);

impl<'a> R<'a> {
    fn take(&mut self, n: usize) -> Option<&'a [u8]> {
        if self.0.len() < n {
            return None;
        }
        let (a, b) = self.0.split_at(n);
        self.0 = b;
        Some(a)
    }
    fn u8(&mut self) -> Option<u8> {
        Some(self.take(1)?[0])
    }
    fn u16(&mut self) -> Option<u16> {
        Some(u16::from_be_bytes(self.take(2)?.try_into().ok()?))
    }
    fn u32(&mut self) -> Option<u32> {
        Some(u32::from_be_bytes(self.take(4)?.try_into().ok()?))
    }
    fn f32_in(&mut self, lo: f32, hi: f32) -> Option<bool> {
        let v = f32::from_be_bytes(self.take(4)?.try_into().ok()?);
        Some(v >= lo && v <= hi) // NaN fails both comparisons
    }
    fn str(&mut self, max: usize) -> Option<&'a str> {
        let n = self.u16()? as usize;
        if n > max {
            return None;
        }
        std::str::from_utf8(self.take(n)?).ok()
    }
    fn in_range(&mut self, lo: u8, hi: u8) -> Option<bool> {
        let v = self.u8()?;
        Some(v >= lo && v <= hi)
    }
}

/// True if `payload` is exactly a well formed body for message `kind`.
pub fn validate(kind: u8, payload: &[u8]) -> bool {
    check(kind, &mut R(payload)) == Some(true)
}

fn check(kind: u8, r: &mut R) -> Option<bool> {
    let mut ok = true;
    match kind {
        1 => {
            r.take(2)?;
            r.str(64)?;
            r.take(32)?;
            r.str(64)?;
        }
        2 => {
            r.take(2)?;
            r.str(64)?;
            r.take(32)?;
            ok = r.in_range(0, 1)?;
        }
        3 => {
            r.take(32)?;
        }
        4 => {
            r.take(20)?;
        }
        5 => ok = r.in_range(1, 6)?,
        6 | 7 => {}
        8 => {
            r.u16()?;
            r.str(512)?;
        }
        9 => {
            r.u32()?;
        }
        16 => {
            ok = r.in_range(1, 3)?;
            ok &= r.f32_in(0.0, 1.0)? & r.f32_in(0.0, 1.0)?;
        }
        17 => {
            ok = r.in_range(1, 2)?;
            let ms = r.u16()?;
            let n = r.u16()?;
            ok &= (1..=10_000).contains(&ms) && (2..=64).contains(&n);
            if !ok {
                return Some(false);
            }
            for _ in 0..n * 2 {
                ok &= r.f32_in(0.0, 1.0)?;
            }
        }
        18 => {
            ok = r.f32_in(0.0, 1.0)? & r.f32_in(0.0, 1.0)?;
            ok &= r.f32_in(-1.0, 1.0)? & r.f32_in(-1.0, 1.0)?;
        }
        19 => ok = r.in_range(1, 5)?,
        20 => ok = r.in_range(1, 14)?,
        21 => {
            r.str(4096)?;
        }
        22 => ok = r.in_range(1, 6)?,
        23 => {
            ok = r.in_range(1, 7)?;
            ok &= r.f32_in(-1.0, 1.0)? & r.f32_in(-1.0, 1.0)?;
        }
        24 => {
            r.u32()?;
            ok = r.in_range(0, 3)?;
        }
        25 => {
            ok = r.in_range(1, 2)?;
            let side = r.u16()?;
            let fps = r.u8()?;
            let rate = r.u32()?;
            ok &= (240..=1080).contains(&side) && (5..=60).contains(&fps) && (200..=20_000).contains(&rate);
        }
        26 => ok = r.in_range(1, 4)?,
        27 => {
            let n = r.u32()? as usize;
            if n > 65_536 {
                return Some(false);
            }
            ok = std::str::from_utf8(r.take(n)?).is_ok();
        }
        28 => {
            let usage = r.u16()?;
            let modifiers = r.u8()?;
            ok = (1..=0xE7).contains(&usage) && modifiers <= 15;
        }
        29 => {
            ok = r.in_range(1, 4)?;
            ok &= r.f32_in(0.0, 1.0)? & r.f32_in(0.0, 1.0)?;
        }
        32 => {
            ok = r.in_range(1, 2)?;
            r.take(16)?;
        }
        40 => {
            r.u32()?;
            let n = r.u32()? as usize;
            if n > 4096 {
                return Some(false);
            }
            r.take(n)?;
        }
        41 => {
            ok = r.in_range(0, 1)?;
            r.take(8)?;
            ok &= !r.0.is_empty();
            r.0 = &[];
        }
        42 => {
            r.take(8)?;
        }
        48 => {
            r.u32()?;
            r.take(8 + 32)?;
            let name = r.str(255)?;
            ok = !name.is_empty() && name != "." && name != ".." && !name.contains(['/', '\\', '\0']);
        }
        49 | 52 => {
            r.take(12)?;
        }
        50 | 54 => {
            r.u32()?;
        }
        51 => {
            r.take(16)?;
            ok = (1..=65_536).contains(&r.0.len());
            r.0 = &[];
        }
        53 => {
            r.u32()?;
            ok = r.in_range(0, 1)?;
        }
        _ => return Some(false),
    }
    Some(ok && r.0.is_empty())
}

pub fn encode(kind: u8, seq: u32, payload: &[u8]) -> Result<Vec<u8>, &'static str> {
    if payload.len() + HEADER > MAX_VIDEO_FRAME {
        return Err("frame too large");
    }
    if !validate(kind, payload) {
        return Err("invalid payload");
    }
    let mut out = Vec::with_capacity(4 + HEADER + payload.len());
    out.extend_from_slice(&((HEADER + payload.len()) as u32).to_be_bytes());
    out.push(VERSION);
    out.push(kind);
    out.extend_from_slice(&seq.to_be_bytes());
    out.extend_from_slice(payload);
    Ok(out)
}

/// Incremental decoder. Any error is fatal for the connection.
pub struct Decoder {
    buf: Vec<u8>,
    max: usize,
}

impl Decoder {
    pub fn new(max: usize) -> Self {
        Decoder { buf: Vec::new(), max: max.clamp(HEADER, MAX_VIDEO_FRAME) }
    }

    pub fn push(&mut self, data: &[u8]) -> Result<Vec<Vec<u8>>, &'static str> {
        self.buf.extend_from_slice(data);
        let mut out = Vec::new();
        let mut at = 0;
        while self.buf.len() - at >= 4 {
            let n = u32::from_be_bytes(self.buf[at..at + 4].try_into().unwrap()) as usize;
            if n < HEADER || n > self.max {
                return Err("bad frame length");
            }
            if self.buf.len() - at - 4 < n {
                break;
            }
            let f = &self.buf[at + 4..at + 4 + n];
            if f[0] != VERSION {
                return Err("bad version");
            }
            if !validate(f[1], &f[HEADER..]) {
                return Err("invalid message");
            }
            out.push(f.to_vec());
            at += 4 + n;
        }
        self.buf.drain(..at);
        if self.buf.capacity() > 262_144 && self.buf.len() < 65_536 {
            self.buf.shrink_to(65_536);
        }
        Ok(out)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn f(v: f32) -> [u8; 4] {
        v.to_be_bytes()
    }

    #[test]
    fn roundtrip_split() {
        let frame = encode(7, 42, &[]).unwrap();
        let mut d = Decoder::new(1024);
        assert!(d.push(&frame[..3]).unwrap().is_empty());
        let got = d.push(&frame[3..]).unwrap();
        assert_eq!(got, vec![vec![1, 7, 0, 0, 0, 42]]);
    }

    #[test]
    fn rejects_bad_input() {
        assert!(Decoder::new(64).push(&[0, 0, 1, 0]).is_err());
        assert!(Decoder::new(64).push(&[0, 0, 0, 6, 2, 7, 0, 0, 0, 0]).is_err());
        assert!(encode(99, 0, &[]).is_err());
        assert!(encode(7, 0, &[0]).is_err());
        let mut tap = vec![1];
        tap.extend(f(0.5));
        tap.extend(f(f32::NAN));
        assert!(!validate(16, &tap));
        let mut offer = vec![0; 44];
        offer.extend([0, 4]);
        offer.extend(b"a/..");
        assert!(!validate(48, &offer));
    }

    #[test]
    fn pointer_message() {
        let mut m = vec![1];
        m.extend(f(0.1));
        m.extend(f(-1.0));
        assert!(validate(23, &m));
        m[0] = 8;
        assert!(!validate(23, &m));
    }

    #[test]
    fn accepts_stroke() {
        let mut s = vec![1, 0, 100, 0, 2];
        for v in [0.0, 0.0, 1.0, 1.0] {
            s.extend(f(v));
        }
        assert!(validate(17, &s));
        s.pop();
        assert!(!validate(17, &s));
    }

    #[test]
    fn key_touch_and_ack() {
        assert!(validate(28, &[0, 0x3A, 5]));
        assert!(!validate(28, &[0, 0, 0]));
        assert!(!validate(28, &[0, 4, 16]));
        let mut touch = vec![1u8];
        touch.extend_from_slice(&0.5f32.to_be_bytes());
        touch.extend_from_slice(&1.0f32.to_be_bytes());
        assert!(validate(29, &touch));
        touch[0] = 5;
        assert!(!validate(29, &touch));
        assert!(validate(42, &[0; 8]));
        assert!(!validate(42, &[0; 7]));
    }
}
