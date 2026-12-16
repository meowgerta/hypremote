use crate::Result;

// Linux evdev codes and XKB modifier masks for pc105.
pub const MODS: [(u32, u32); 4] = [(4, 29), (8, 56), (1, 42), (64, 125)];
pub fn parse(arg: &str) -> Result<(u32, u32)> {
    let (mask, key) = arg.split_once(' ').ok_or("format")?;
    let m = mask.parse::<u32>()?;
    if m & !77 != 0 {
        return Err("modifier".into());
    }
    let code = match key {
        "esc" => 1,
        "back" => 14,
        "tab" => 15,
        "enter" => 28,
        "space" => 57,
        "left" => 105,
        "right" => 106,
        "up" => 103,
        "down" => 108,
        "home" => 102,
        "end" => 107,
        "pgup" => 104,
        "pgdn" => 109,
        "ins" => 110,
        "del" => 111,
        "print" => 99,
        "pause" => 119,
        "menu" => 127,
        "ctrl" => 29,
        "alt" => 56,
        "shift" => 42,
        "super" => 125,
        "f11" => 87,
        "f12" => 88,
        _ if key.starts_with('f') && key.len() > 1 => {
            let n = key[1..].parse::<u32>()?;
            if !(1..=10).contains(&n) {
                return Err("F key".into());
            }
            58 + n
        }
        _ if key.len() == 1 => {
            let index = "1234567890-=qwertyuiop[]asdfghjkl;'`\\zxcvbnm,./"
                .find(key)
                .ok_or("key")? as u32;
            match index {
                0..=11 => index + 2,
                12..=23 => index + 4,
                24..=35 => index + 6,
                _ => index + 7,
            }
        }
        _ => return Err("key".into()),
    };
    Ok((code, m))
}
#[test]
fn shortcuts() {
    for (s, key, mask) in [
        ("4 c", 46, 4),
        ("8 tab", 15, 8),
        ("5 z", 44, 5),
        ("64 enter", 28, 64),
        ("12 del", 111, 12),
        ("0 f1", 59, 0),
        ("0 f10", 68, 0),
        ("0 f11", 87, 0),
        ("0 f12", 88, 0),
        ("0 f", 33, 0),
        ("0 a", 30, 0),
        ("0 /", 53, 0),
    ] {
        assert_eq!(parse(s).unwrap(), (key, mask));
    }
    for s in ["2 a", "0 f13", "0 ", "-1 a", "0 unknown"] {
        assert!(parse(s).is_err())
    }
}
