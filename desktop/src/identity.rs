use crate::{Result, SecureRandom, SystemRandom};
use std::{
    fs,
    io::Write,
    os::unix::fs::{DirBuilderExt, MetadataExt},
    path::Path,
};

pub fn secret() -> Result<String> {
    let mut bytes = [0; 16];
    SystemRandom::new().fill(&mut bytes).map_err(|_| "rng")?;
    Ok(hex::encode(bytes))
}

pub struct Identity {
    pub cert: Vec<u8>,
    pub key: Vec<u8>,
    pub token: String,
}
impl Identity {
    fn new() -> Result<Self> {
        let cert = rcgen::generate_simple_self_signed(vec!["hypremote.local".to_string()])?;
        Ok(Self {
            cert: cert.cert.der().to_vec(),
            key: cert.key_pair.serialize_der(),
            token: secret()?,
        })
    }
    pub fn load(dir: &Path, reset: bool) -> Result<(Self, bool)> {
        fs::DirBuilder::new()
            .recursive(true)
            .mode(0o700)
            .create(dir)?;
        let path = dir.join("identity");
        if !reset && path.try_exists()? {
            let meta = path.symlink_metadata()?;
            if !meta.is_file() || meta.mode() & 0o077 != 0 {
                return Err(crate::tr(
                    "Проверьте права на identity (0600)",
                    "Check identity file permissions (0600)",
                )
                .into());
            }
            let raw = fs::read_to_string(path)?;
            let mut fields = raw.lines();
            let cert = hex::decode(fields.next().ok_or("cert")?)?;
            let key = hex::decode(fields.next().ok_or("key")?)?;
            let token = fields.next().ok_or("token")?.to_owned();
            if hex::decode(&token)?.len() != 16 {
                return Err("token".into());
            }
            return Ok((Self { cert, key, token }, false));
        }
        let id = Self::new()?;
        let mut f = tempfile::NamedTempFile::new_in(dir)?;
        writeln!(
            f,
            "{}\n{}\n{}",
            hex::encode(&id.cert),
            hex::encode(&id.key),
            id.token
        )?;
        f.as_file().sync_all()?;
        f.persist(path)?;
        Ok((id, true))
    }
}
#[test]
fn persistence() -> Result<()> {
    let dir = tempfile::tempdir()?;
    let (a, fresh) = Identity::load(dir.path(), false)?;
    assert!(fresh);
    let (b, fresh) = Identity::load(dir.path(), false)?;
    assert!(!fresh);
    assert_eq!(a.cert, b.cert);
    assert_eq!(a.key, b.key);
    assert_eq!(a.token, b.token);
    let (c, _) = Identity::load(dir.path(), true)?;
    assert_ne!(a.token, c.token);
    assert_ne!(a.cert, c.cert);
    Ok(())
}
