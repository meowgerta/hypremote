use super::*;
use std::{path::PathBuf, sync::Mutex};
pub type Shared = Arc<Mutex<Settings>>;
pub const LIMITS: [(u32, u32); 5] = [(1, 200), (0, 1), (0, 1), (200, 1000), (2, 30)];
pub const DEFAULT: [u32; 5] = [100, 0, 1, 450, 12];
pub struct Settings {
    path: Option<PathBuf>,
    pub values: [u32; 5],
    revisions: [u64; 5],
    pub theme: usize,
    pub caelestia: bool,
    pub accent: usize,
    pub failed: bool,
    pub language: usize,
    pub hide_address: bool,
    dirty_since: Option<Instant>,
}
impl Settings {
    pub fn logo_path(&self) -> Option<PathBuf> {
        self.path.as_ref().map(|p| p.with_file_name("logo-time"))
    }
    pub fn load(path: Option<PathBuf>) -> Shared {
        let mut s = Self {
            path,
            values: DEFAULT,
            revisions: [0; 5],
            theme: 0,
            caelestia: false,
            accent: 0,
            failed: false,
            language: 0,
            hide_address: false,
            dirty_since: None,
        };
        if let Some(file) = s.path.as_ref().and_then(|p| std::fs::read(p).ok()) {
            // Older settings omit the local language and, before that, IP masking.
            if let Ok((data, theme, caelestia, accent, hide, language)) =
                serde_json::from_slice::<(String, usize, bool, usize, bool, usize)>(&file)
                    .or_else(|_| {
                        serde_json::from_slice::<(String, usize, bool, usize, bool)>(&file)
                            .map(|(d, t, c, a, h)| (d, t, c, a, h, 0))
                    })
                    .or_else(|_| {
                        serde_json::from_slice::<(String, usize, bool, usize)>(&file)
                            .map(|(d, t, c, a)| (d, t, c, a, false, 0))
                    })
            {
                if language <= 2 {
                    s.language = language;
                }
                if let Ok((v, r)) = parse(&data) {
                    s.values = v;
                    s.revisions = r;
                }
                s.hide_address = hide;
                s.theme = theme.min(2);
                s.caelestia = caelestia;
                s.accent = accent.min(0xffffff + 6);
            }
        }
        Arc::new(Mutex::new(s))
    }
    fn wire(&self) -> String {
        (0..5)
            .map(|i| format!("{}:{}", self.values[i], self.revisions[i]))
            .collect::<Vec<_>>()
            .join(",")
    }
    pub fn flush_pending(&mut self, force: bool) {
        if self
            .dirty_since
            .is_some_and(|t| force || t.elapsed() >= Duration::from_millis(220))
        {
            self.save();
        }
    }
    pub fn save(&mut self) {
        self.dirty_since = None;
        if let Some(path) = &self.path {
            let persist = || -> Result<()> {
                let mut file = tempfile::NamedTempFile::new_in(path.parent().unwrap())?;
                serde_json::to_writer(
                    &mut file,
                    &(
                        self.wire(),
                        self.theme,
                        self.caelestia,
                        self.accent,
                        self.hide_address,
                        self.language,
                    ),
                )?;
                file.persist(path)?;
                Ok(())
            };
            self.failed = persist().is_err();
        }
    }
    pub fn set(&mut self, i: usize, v: u32) {
        if self.values[i] == v {
            return;
        }
        self.values[i] = v;
        let now = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .unwrap_or_default()
            .as_millis() as u64;
        self.revisions[i] = now.max(self.revisions[i] + 1);
        // Keep sync live, coalesce rapid slider edits before atomic replacement.
        self.dirty_since = Some(Instant::now());
    }
    pub fn exchange(&mut self, data: &str) -> Result<String> {
        let (values, revisions) = parse(data)?;
        let mut changed = false;
        for i in 0..5 {
            if revisions[i] > self.revisions[i]
                || (revisions[i] == self.revisions[i] && values[i] != self.values[i])
            {
                self.values[i] = values[i];
                self.revisions[i] = revisions[i];
                changed = true;
            }
        }
        if changed {
            self.save()
        }
        Ok(self.wire())
    }
}
fn parse(s: &str) -> Result<([u32; 5], [u64; 5])> {
    let mut fields = s.split(',');
    let (mut v, mut r) = ([0; 5], [0; 5]);
    for (i, (lo, hi)) in LIMITS.into_iter().enumerate() {
        let (value, revision) = fields
            .next()
            .and_then(|f| f.split_once(':'))
            .ok_or("settings")?;
        v[i] = value.parse()?;
        r[i] = revision.parse()?;
        if !(lo..=hi).contains(&v[i]) || r[i] > 253402300799999 || (i == 3 && v[i] % 25 != 0) {
            return Err("range".into());
        }
    }
    if fields.next().is_some() {
        return Err("settings".into());
    }
    Ok((v, r))
}
#[test]
fn merge_and_reload() {
    let dir = tempfile::tempdir().unwrap();
    let path = Some(dir.path().join("settings.json"));
    let s = Settings::load(path.clone());
    let mut prefs = s.lock().unwrap();
    prefs.set(0, 125);
    prefs.exchange("90:1,1:5,1:1,500:1,18:2").unwrap();
    assert_eq!(prefs.values, [125, 1, 1, 500, 18]);
    assert!(prefs.exchange("0:5,1:5,1:1,500:1,18:2").is_err());
    assert_eq!(Settings::load(path).lock().unwrap().values, prefs.values);
}

#[test]
fn legacy_settings_and_drag() {
    let dir = tempfile::tempdir().unwrap();
    let path = dir.path().join("settings.json");
    std::fs::write(&path, r#"["100:1,0:1,1:1,450:1,12:1",2,true,3]"#).unwrap();
    let p = Settings::load(Some(path.clone()));
    let mut s = p.lock().unwrap();
    assert!(s.caelestia && !s.hide_address);
    assert_eq!(s.language, 0);
    s.language = 2;
    s.hide_address = true;
    for n in 101..=150 {
        s.set(0, n);
    }
    assert_eq!(
        Settings::load(Some(path.clone())).lock().unwrap().values[0],
        100
    );
    s.flush_pending(true);
    let new = Settings::load(Some(path));
    let n = new.lock().unwrap();
    assert_eq!(n.values[0], 150);
    assert_eq!(n.language, 2);
    assert!(n.hide_address && n.caelestia);
}
