mod language;
use language::tr;
mod identity;
mod keys;
mod motion;
mod palette;
mod settings;
mod ui;
use ring::{
    digest,
    rand::{SecureRandom, SystemRandom},
};
use std::{
    collections::HashMap,
    io::{BufRead, BufReader, Read, Seek, Write},
    net::{Ipv4Addr, TcpListener, TcpStream},
    os::fd::AsFd,
    process::{Command, Stdio},
    sync::Arc,
    time::{Duration, Instant},
};
use wayland_client::{
    delegate_noop,
    globals::{registry_queue_init, GlobalListContents},
    protocol::{
        wl_pointer::{Axis, ButtonState},
        wl_registry,
        wl_seat::WlSeat,
    },
    Connection, Dispatch, QueueHandle,
};
use wayland_protocols_misc::zwp_virtual_keyboard_v1::client::{
    zwp_virtual_keyboard_manager_v1::ZwpVirtualKeyboardManagerV1 as KM,
    zwp_virtual_keyboard_v1::ZwpVirtualKeyboardV1 as Keyboard,
};
use wayland_protocols_wlr::virtual_pointer::v1::client::{
    zwlr_virtual_pointer_manager_v1::ZwlrVirtualPointerManagerV1 as PM,
    zwlr_virtual_pointer_v1::ZwlrVirtualPointerV1 as Pointer,
};
use xkbcommon::xkb;
type Result<T> = std::result::Result<T, Box<dyn std::error::Error>>;
struct State;
impl Dispatch<wl_registry::WlRegistry, GlobalListContents> for State {
    fn event(
        _: &mut State,
        _: &wl_registry::WlRegistry,
        _: wl_registry::Event,
        _: &GlobalListContents,
        _: &Connection,
        _: &QueueHandle<State>,
    ) {
    }
}
delegate_noop!(State:ignore WlSeat);
delegate_noop!(State:ignore KM);
delegate_noop!(State:ignore PM);
delegate_noop!(State:ignore Keyboard);
delegate_noop!(State:ignore Pointer);

type KeyMap = HashMap<char, (u32, u32, u32)>;
fn layout() -> Result<(String, KeyMap)> {
    let ctx = xkb::Context::new(0);
    let map = xkb::Keymap::new_from_names(&ctx, "evdev", "pc105", "us,ru", "", None, 0)
        .ok_or(crate::tr("Ошибка XKB", "XKB error"))?;
    let mut chars = HashMap::new();
    for group in 0..2 {
        for shift in 0..2 {
            for key in 2..=57 {
                for sym in map.key_get_syms_by_level((key + 8u32).into(), group, shift) {
                    if let Some(ch) =
                        char::from_u32(xkb::keysym_to_utf32(*sym)).filter(|c| !c.is_control())
                    {
                        chars.entry(ch).or_insert((key, shift, group));
                    }
                }
            }
        }
    }
    Ok((map.get_as_string(1) + "\0", chars))
}
fn input(check: bool) -> Result<impl FnMut(&str) -> Result<()>> {
    let conn = Connection::connect_to_env()?;
    let (globals, mut queue) = registry_queue_init::<State>(&conn)?;
    let h = queue.handle();
    let seat: WlSeat = globals.bind(&h, 1..=5, ())?;
    let pm: PM = globals.bind(&h, 1..=1, ())?;
    let km: KM = globals.bind(&h, 1..=1, ())?;
    let (map, chars) = layout()?;
    let devices = if check {
        None
    } else {
        let p = pm.create_virtual_pointer(Some(&seat), &h, ());
        let k = km.create_virtual_keyboard(&seat, &h, ());
        let mut file = tempfile::tempfile()?;
        file.write_all(map.as_bytes())?;
        file.rewind()?;
        k.keymap(1, file.as_fd(), map.len() as u32);
        Some((p, k))
    };
    queue.roundtrip(&mut State)?;
    let start = Instant::now();
    Ok(move |line: &str| {
        let Some((p, k)) = &devices else {
            return Ok(());
        };
        let t = start.elapsed().as_millis() as u32;
        let type_key = |code, mods, group| {
            k.modifiers(mods, 0, 0, group);
            k.key(t, code, 1);
            k.key(t, code, 0);
            k.modifiers(0, 0, 0, 0);
        };
        let (cmd, arg) = line.split_once(' ').unwrap_or((line, ""));
        match cmd {
            "P" => {}
            "M" => {
                let (x, y) = arg.split_once(' ').ok_or("motion")?;
                let delta = |v: &str| -> Result<f64> { Ok(v.parse::<i32>()? as f64) };
                p.motion(t, delta(x)?, delta(y)?);
                p.frame()
            }
            "L+" | "R+" | "L-" | "R-" => {
                p.button(
                    t,
                    if cmd.starts_with('L') { 272 } else { 273 },
                    if cmd.ends_with('+') {
                        ButtonState::Pressed
                    } else {
                        ButtonState::Released
                    },
                );
                p.frame()
            }
            "L" | "R" => {
                for state in [ButtonState::Pressed, ButtonState::Released] {
                    p.button(t, if cmd == "L" { 272 } else { 273 }, state);
                    p.frame()
                }
            }
            "S" => {
                p.axis(
                    t,
                    Axis::VerticalScroll,
                    arg.parse::<i32>()?.clamp(-100, 100) as f64,
                );
                p.frame()
            }
            "T" => {
                for ch in arg.chars() {
                    if let Some(&(key, mods, g)) = chars.get(&ch) {
                        type_key(key, mods, g)
                    }
                }
            }
            "K" => {
                let (code, mask) = keys::parse(arg)?;
                let mut held = 0;
                for (bit, key) in keys::MODS {
                    if mask & bit != 0 {
                        k.key(t, key, 1);
                        held |= bit;
                        k.modifiers(held, 0, 0, 0);
                    }
                }
                k.key(t, code, 1);
                k.key(t, code, 0);
                for (bit, key) in keys::MODS.into_iter().rev() {
                    if mask & bit != 0 {
                        k.key(t, key, 0);
                        held &= !bit;
                        k.modifiers(held, 0, 0, 0);
                    }
                }
            }
            _ => return Err("command".into()),
        }
        // No synchronous compositor round trips during continuous movement.
        if matches!(cmd, "M" | "S") {
            queue.flush()?;
        } else {
            queue.roundtrip(&mut State)?;
        }
        Ok(())
    })
}
#[derive(Clone, PartialEq)]
enum Mode {
    Ready,
    Pair(String, Instant),
    Online(std::net::IpAddr),
    Paused,
    Error(String),
}
impl Mode {
    fn pair(code: String) -> Self {
        Self::Pair(code, Instant::now() + Duration::from_secs(180))
    }
    fn expire(&mut self, now: Instant) {
        if matches!(self,Self::Pair(_,until) if now>=*until) {
            *self = Self::Ready
        }
    }
}
#[test]
fn expires_only_unused_ticket() {
    let mut m = Mode::pair("test".into());
    m.expire(Instant::now() + Duration::from_secs(181));
    assert!(matches!(m, Mode::Ready));
    let mut m = Mode::Paused;
    m.expire(Instant::now());
    assert!(matches!(m, Mode::Paused));
}
type ReceiverState = Arc<std::sync::Mutex<Mode>>;

struct Held<'a> {
    output: &'a motion::Output,
    down: [bool; 2],
}
impl Drop for Held<'_> {
    fn drop(&mut self) {
        for (i, key) in ["L-", "R-"].iter().enumerate() {
            if self.down[i] {
                let _ = self.output.send(key);
            }
        }
    }
}
fn serve(
    s: TcpStream,
    cfg: Arc<rustls::ServerConfig>,
    token: &str,
    state: &ReceiverState,
    prefs: &settings::Shared,
    dry: bool,
) -> Result<()> {
    s.set_nodelay(true)?;
    s.set_read_timeout(Some(Duration::from_secs(5)))?;
    s.set_write_timeout(Some(Duration::from_secs(5)))?;
    let tls = rustls::StreamOwned::new(rustls::ServerConnection::new(cfg)?, s);
    let mut r = BufReader::new(tls);
    let mut auth = [0; 33];
    r.read_exact(&mut auth)?;
    let peer = r.get_ref().sock.peer_addr()?.ip();
    let mut mode = state.lock().unwrap();
    if matches!(*mode, Mode::Paused) {
        return Ok(());
    }
    mode.expire(Instant::now());
    let pairing = matches!(&*mode, Mode::Pair(s,_) if auth[..32] == *s.as_bytes());
    if (!pairing && auth[..32] != *token.as_bytes()) || auth[32] != 10 {
        return Err(crate::tr("Ключ не совпал", "Key mismatch").into());
    }
    let output = motion::Output::new(dry)?;
    let mut buttons = Held {
        output: &output,
        down: [false; 2],
    };
    r.get_mut()
        .sock
        .set_read_timeout(Some(Duration::from_secs(35)))?;
    *mode = Mode::Online(peer);
    drop(mode);
    if pairing {
        writeln!(r.get_mut(), "OK {token}")?;
    } else {
        r.get_mut().write_all(b"OK\n")?;
    }
    r.get_mut().flush()?;
    println!(
        "{}",
        crate::tr(
            "Телефон подключён. Для остановки нажмите Ctrl+C.",
            "Phone connected. Press Ctrl+C to stop."
        )
    );
    loop {
        let mut line = String::new();
        if (&mut r).take(2048).read_line(&mut line)? == 0 {
            break;
        }
        let line = line.strip_suffix('\n').ok_or("frame")?;
        if matches!(*state.lock().unwrap(), Mode::Paused) {
            break;
        }
        if let Some(data) = line.strip_prefix("S ").filter(|s| s.contains(':')) {
            let response = prefs.lock().unwrap().exchange(data)?;
            writeln!(r.get_mut(), "S {response}")?;
            r.get_mut().flush()?;
            continue;
        }
        if line == "P" {
            output.send("P")?;
            r.get_mut().write_all(b"P\n")?;
            r.get_mut().flush()?;
            continue;
        }
        if let Some(key) = line.strip_prefix("K ") {
            keys::parse(key)?;
        }
        if matches!(line, "L+" | "R+" | "L-" | "R-" | "L" | "R") {
            let index = usize::from(line.starts_with('R'));
            if line.len() == 2 {
                let press = line.ends_with('+');
                if buttons.down[index] != press {
                    output.send(line)?;
                    buttons.down[index] = press;
                }
                continue;
            }
            if buttons.down[index] {
                continue;
            }
        }
        output.send(line)?;
        if line.starts_with("T ") {
            r.get_mut().write_all(b"T\n")?;
            r.get_mut().flush()?;
        }
    }
    Ok(())
}
fn main() -> Result<()> {
    let args = std::env::args().skip(1).collect::<Vec<_>>();
    if args == ["--version"] {
        println!("hypremote {}", env!("CARGO_PKG_VERSION"));
        return Ok(());
    }
    if args == ["--help"] {
        println!("hypremote [--cli] [--pair] [--reset] [PRIVATE_IP]\nhypremote --preview | --check | --version");
        return Ok(());
    }
    if args == ["--check"] {
        let _probe = input(true)?;
        println!(
            "{}",
            crate::tr(
                "Wayland и раскладки доступны",
                "Wayland and keyboard layouts are available"
            )
        );
        return Ok(());
    }
    if args == ["--preview"] {
        return ui::show(
            Ipv4Addr::new(192, 168, 1, 45),
            "0".repeat(64),
            Arc::new(std::sync::Mutex::new(Mode::Ready)),
            Default::default(),
            settings::Settings::load(None),
        );
    }
    let gui = !args
        .iter()
        .any(|a| matches!(a.as_str(), "--cli" | "--test"));
    let result = run(args, gui);
    if gui {
        if let Err(e) = &result {
            ui::error(&e.to_string());
        }
    }
    result
}
// Prefer Ethernet and Wi-Fi, but keep bridge-only hosts usable.
fn interface_rank(name: &str) -> u8 {
    if ["en", "eth", "wl"]
        .iter()
        .any(|prefix| name.starts_with(prefix))
    {
        0
    } else if [
        "docker",
        "virbr",
        "veth",
        "br-",
        "podman",
        "wg",
        "tailscale",
    ]
    .iter()
    .any(|prefix| name.starts_with(prefix))
    {
        2
    } else {
        1
    }
}
#[test]
fn prefer_lan() {
    assert!(interface_rank("enp5s0") < interface_rank("docker0"));
    assert!(interface_rank("wlan0") < interface_rank("br-123"));
}
fn run(args: Vec<String>, gui: bool) -> Result<()> {
    let dry = args == ["--test"];
    let pair = args.iter().any(|a| a == "--pair");
    let reset = args.iter().any(|a| a == "--reset");
    let temp = tempfile::tempdir()?;
    let dir = if dry {
        temp.path().to_path_buf()
    } else {
        std::path::PathBuf::from(std::env::var("HOME")?).join(".local/share/material-remote")
    };
    let args: Vec<_> = args
        .into_iter()
        .filter(|a| a != "--pair" && a != "--reset" && a != "--cli")
        .collect();
    let addr = if dry {
        Ipv4Addr::LOCALHOST
    } else if let Some(s) = args.first() {
        s.parse()?
    } else {
        if_addrs::get_if_addrs()?
            .into_iter()
            .filter(|i| !i.name.starts_with("tun"))
            .filter_map(|i| match i.ip() {
                std::net::IpAddr::V4(a) if a.is_private() => Some((interface_rank(&i.name), a)),
                _ => None,
            })
            .min_by_key(|(priority, _)| *priority)
            .map(|(_, ip)| ip)
            .ok_or(crate::tr(
                "Укажите IPv4 локальной сети",
                "Enter your local IPv4 address",
            ))?
    };
    if !dry {
        if !addr.is_private() {
            return Err(
                crate::tr("Нужен частный IPv4", "A private IPv4 address is required").into(),
            );
        }
        let _probe = input(true)?;
    }
    let listener = TcpListener::bind((addr, 48484)).map_err(|e| {
        if e.kind() == std::io::ErrorKind::AddrInUse {
            std::io::Error::new(
                e.kind(),
                crate::tr(
                    "Порт 48484 уже занят. Проверьте, не запущен ли hypremote.",
                    "Port 48484 is busy. Check whether hypremote is already running.",
                ),
            )
        } else {
            e
        }
    })?;
    let (id, fresh) = identity::Identity::load(&dir, reset)?;
    let der = rustls::pki_types::CertificateDer::from(id.cert);
    let pin = hex::encode(digest::digest(&digest::SHA256, &der));
    // Keep the existing TLS provider explicit until a provider migration is tested.
    let mut config = rustls::ServerConfig::builder_with_provider(Arc::new(
        rustls::crypto::ring::default_provider(),
    ))
    .with_safe_default_protocol_versions()?
    .with_no_client_auth()
    .with_single_cert(
        vec![der],
        rustls::pki_types::PrivatePkcs8KeyDer::from(id.key).into(),
    )?;
    config.alpn_protocols = vec![b"hypremote-sync2".to_vec(), b"hypremote-sync1".to_vec()];
    let config = Arc::new(config);
    let prefs = settings::Settings::load(Some(dir.join("settings.json")));
    let ticket = if fresh || pair {
        Some(identity::secret()?)
    } else {
        None
    };
    let state = Arc::new(std::sync::Mutex::new(
        ticket.clone().map_or(Mode::Ready, Mode::pair),
    ));
    if gui {
        let server = state.clone();
        let sync = prefs.clone();
        let socket = Arc::new(std::sync::Mutex::new(None));
        let active = socket.clone();
        std::thread::spawn(move || {
            if let Err(e) = listen(
                listener,
                config,
                id.token,
                server.clone(),
                dry,
                active,
                sync,
            ) {
                *server.lock().unwrap() = Mode::Error(e.to_string());
            }
        });
        return ui::show(addr, pin, state, socket, prefs);
    }
    if !dry {
        if crate::language::russian() {
            println!("hypremote   {addr}:48484   •   Ctrl+C для выхода")
        } else {
            println!("hypremote   {addr}:48484   •   Press Ctrl+C to quit")
        };
    }
    if let Some(code) = &ticket {
        let qr = format!("MR2|{addr}|{pin}|{code}");
        if dry {
            println!("{qr}")
        } else {
            println!(
                "{}",
                crate::tr(
                    "Одноразовый QR-код на 3 минуты. Никому его не показывайте.",
                    "One-time QR code valid for 3 minutes. Keep it private."
                )
            );
            let mut child = Command::new("qrencode")
                .args(["-t", "UTF8", "-m", "4"])
                .stdin(Stdio::piped())
                .spawn()?;
            child.stdin.take().unwrap().write_all(qr.as_bytes())?;
            if !child.wait()?.success() {
                return Err("qrencode".into());
            }
        }
    } else {
        println!(
            "{}",
            crate::tr(
                "Ожидание телефона. Для нового QR-кода перезапустите с --pair.",
                "Waiting for phone. Restart with --pair for a new QR code."
            )
        );
    }
    listen(
        listener,
        config,
        id.token,
        state,
        dry,
        Default::default(),
        prefs,
    )
}
type Socket = Arc<std::sync::Mutex<Option<TcpStream>>>;
fn listen(
    listener: TcpListener,
    config: Arc<rustls::ServerConfig>,
    token: String,
    state: ReceiverState,
    dry: bool,
    socket: Socket,
    prefs: settings::Shared,
) -> Result<()> {
    for stream in listener.incoming() {
        let stream = stream?;
        *socket.lock().unwrap() = Some(stream.try_clone()?);
        if matches!(*state.lock().unwrap(), Mode::Paused) {
            socket.lock().unwrap().take();
            continue;
        }
        let result = serve(stream, config.clone(), &token, &state, &prefs, dry);
        socket.lock().unwrap().take();
        let mut mode = state.lock().unwrap();
        if matches!(*mode, Mode::Online(_)) {
            *mode = Mode::Ready
        }
        if let Err(e) = result {
            if crate::language::russian() {
                eprintln!("Соединение закрыто: {e}")
            } else {
                eprintln!("Connection closed: {e}")
            }
        }
    }
    Ok(())
}
#[test]
fn bilingual() {
    let (_, m) = layout().unwrap();
    for ch in "Привет, Ёж! Hello 123".chars() {
        assert!(m.contains_key(&ch), "{ch}")
    }
}
