use sha2::{Digest, Sha256};

/// Short authentication string both users compare during pairing.
pub fn pairing_code(target: &[u8], controller: &[u8], server_nonce: &[u8], client_nonce: &[u8]) -> String {
    let mut h = Sha256::new();
    for part in [b"veltrix-sas-v1".as_slice(), target, controller, server_nonce, client_nonce] {
        h.update(part);
    }
    let d = h.finalize();
    format!("{:06}", u32::from_be_bytes([d[0], d[1], d[2], d[3]]) % 1_000_000)
}

/// Maps a view point onto aspect-fit (letterboxed) content, normalized 0..1.
pub fn map_point(x: f32, y: f32, vw: i32, vh: i32, fw: i32, fh: i32) -> Option<[f32; 2]> {
    if vw <= 0 || vh <= 0 || fw <= 0 || fh <= 0 {
        return None;
    }
    let s = (vw as f32 / fw as f32).min(vh as f32 / fh as f32);
    let (w, h) = (fw as f32 * s, fh as f32 * s);
    let nx = (x - (vw as f32 - w) / 2.0) / w;
    let ny = (y - (vh as f32 - h) / 2.0) / h;
    ((0.0..=1.0).contains(&nx) && (0.0..=1.0).contains(&ny)).then_some([nx, ny])
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn code_is_stable_and_order_sensitive() {
        let a = pairing_code(b"t", b"c", b"s", b"n");
        assert_eq!(a.len(), 6);
        assert_eq!(a, pairing_code(b"t", b"c", b"s", b"n"));
        assert_ne!(a, pairing_code(b"c", b"t", b"s", b"n"));
    }

    #[test]
    fn letterbox() {
        assert_eq!(map_point(50.0, 100.0, 100, 200, 100, 100), Some([0.5, 0.5]));
        assert_eq!(map_point(50.0, 10.0, 100, 200, 100, 100), None);
        assert_eq!(map_point(f32::NAN, 0.0, 1, 1, 1, 1), None);
    }
}
