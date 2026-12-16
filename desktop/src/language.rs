use std::{env, sync::OnceLock};

use std::sync::atomic::{AtomicUsize, Ordering};
static CHOICE: AtomicUsize = AtomicUsize::new(0);

pub fn set(choice: usize) {
    CHOICE.store(choice, Ordering::Relaxed);
}

fn select(locale: &str) -> bool {
    for tag in locale.split(':') {
        match tag.split(['_', '-', '.', '@']).next().unwrap_or("") {
            "ru" => return true,
            "en" | "C" | "POSIX" => return false,
            _ => {}
        }
    }
    false
}

pub fn russian() -> bool {
    match CHOICE.load(Ordering::Relaxed) {
        1 => return true,
        2 => return false,
        _ => {}
    }
    static RU: OnceLock<bool> = OnceLock::new();
    *RU.get_or_init(|| {
        ["LANGUAGE", "LC_ALL", "LC_MESSAGES", "LANG"]
            .iter()
            .filter_map(|key| {
                let value = env::var(key).ok()?;
                // Some launchers set a generic message locale despite a localized LANG.
                if matches!(value.as_str(), "C.UTF-8" | "C.utf8") {
                    return None;
                }
                Some(value)
            })
            .find(|value| !value.is_empty())
            .is_some_and(|locale| select(&locale))
    })
}

pub fn tr(ru: &'static str, en: &'static str) -> &'static str {
    if russian() {
        ru
    } else {
        en
    }
}

#[test]
fn language_preferences() {
    assert!(select("ru_RU.UTF-8"));
    assert!(select("fr:ru-RU:en"));
    assert!(!select("en_GB:ru"));
    assert!(!select("C.UTF-8"));
    assert!(!select("de_DE"));
}
