use gtk::glib;
pub const SWATCHES: [(&str, &str); 6] = [
    ("afcaff", "305c99"),
    ("cbb7ff", "63459e"),
    ("70dccc", "006b60"),
    ("ffb1c5", "993956"),
    ("ffba91", "904d22"),
    ("c0da85", "526a1c"),
];
const ROLES: [&str; 13] = [
    "background",
    "onSurface",
    "surfaceContainer",
    "surfaceContainerHigh",
    "onSurfaceVariant",
    "primary",
    "onPrimary",
    "primaryContainer",
    "onPrimaryContainer",
    "outline",
    "secondaryContainer",
    "onSecondaryContainer",
    "tertiary",
];
pub fn path() -> std::path::PathBuf {
    std::env::var_os("XDG_STATE_HOME")
        .filter(|p| !p.is_empty())
        .map(std::path::PathBuf::from)
        .unwrap_or_else(|| glib::home_dir().join(".local/state"))
        .join("caelestia/scheme.json")
}
pub fn read() -> Option<[String; 13]> {
    let path = path();
    let data: serde_json::Value = serde_json::from_slice(&std::fs::read(path).ok()?).ok()?;
    let mut result = std::array::from_fn(|_| String::new());
    for (i, key) in ROLES.iter().enumerate() {
        let value = data["colours"][key].as_str()?.trim_start_matches('#');
        if value.len() != 6 || !value.bytes().all(|b| b.is_ascii_hexdigit()) {
            return None;
        }
        result[i] = value.to_owned();
    }
    Some(result)
}
pub fn accent(mode: usize, index: usize) -> String {
    match SWATCHES.get(index) {
        Some(&(a, b)) => if mode == 1 { b } else { a }.to_owned(),
        None => format!("{:06x}", index - 6),
    }
}
pub fn style(mode: usize, index: usize, scheme: Option<&[String; 13]>) -> String {
    let (a, b) = SWATCHES[index.min(5)];
    let custom = accent(mode, index);
    let rgb = index.saturating_sub(6);
    let luminance = 299 * (rgb >> 16) + 587 * ((rgb >> 8) & 255) + 114 * (rgb & 255);
    let ink = if luminance > 145000 {
        "101219"
    } else {
        "ffffff"
    };
    let dark = [
        "111318", "e4e6ef", "1e2129", "2b303c", "bec6d6", a, "111318", b, "ffffff", "858fa5",
        "3e475c", "dde5ff", "e6b9df",
    ];
    let light = [
        "f6f7ff", "191c24", "e9edf7", "dfe4f0", "434956", b, "ffffff", a, "141928", "737b8d",
        "dce4fc", "192337", "80507b",
    ];
    let mut colors = if mode == 1 { light } else { dark };
    if mode == 2 {
        colors[0] = "000000";
        colors[2] = "131416";
        colors[3] = "212326"
    }
    // Derive the surface and container layers from the user-selected seed.
    let seed = accent(mode, index);
    let blend = |a: &str, b: &str, t: u32| -> String {
        let a = u32::from_str_radix(a, 16).unwrap();
        let b = u32::from_str_radix(b, 16).unwrap();
        let part = |shift: u32| (((a >> shift) & 255) * (100 - t) + ((b >> shift) & 255) * t) / 100;
        format!("{:02x}{:02x}{:02x}", part(16), part(8), part(0))
    };
    let tint = blend(
        if mode == 1 { "ffffff" } else { "101014" },
        &seed,
        if mode == 1 { 22 } else { 32 },
    );
    let secondary = blend(colors[3], &seed, 14);
    let surface = blend(colors[2], &seed, 4);
    let high = blend(colors[3], &seed, 5);
    colors[2] = &surface;
    colors[3] = &high;
    let fixed = blend("0d1226", b, 78);
    colors[7] = if index >= 6 {
        &tint
    } else if mode == 1 {
        a
    } else {
        &fixed
    };
    colors[8] = colors[1];
    colors[10] = &secondary;
    colors[11] = colors[1];
    let custom_dark = blend(&custom, "000000", 52);
    let custom_light = blend(&custom, "ffffff", 55);
    if index >= 6 {
        colors[5] = &custom;
        colors[6] = ink;
        let too_dim = (mode != 1 && luminance < 145000) || (mode == 1 && luminance > 125000);
        if too_dim {
            colors[5] = if mode == 1 {
                &custom_dark
            } else {
                &custom_light
            };
            colors[6] = if mode == 1 { "ffffff" } else { "111318" };
        }
    }
    if let Some(dynamic) = scheme {
        colors = std::array::from_fn(|i| dynamic[i].as_str())
    }
    let mut css = String::new();
    for (name, color) in ROLES.iter().zip(colors) {
        css += &format!("@define-color hr{name} #{color};\n");
    }
    css
}
pub fn base() -> String {
    let mut css = String::new();
    for (i, (a, b)) in SWATCHES.iter().enumerate() {
        css += &format!(
            ".swatch.s{i} {{ background: linear-gradient(to bottom, #{a} 50%, #{b} 50%); }}\n"
        );
    }
    css + include_str!("ui.css")
}
