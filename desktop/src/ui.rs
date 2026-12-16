mod preferences;
#[cfg(test)]
thread_local! {static PAINT:std::cell::Cell<Option<Instant>>=const{std::cell::Cell::new(None)};static TIMING:std::cell::Cell<Option<Instant>>=const{std::cell::Cell::new(None)};}
use super::*;
use gtk::{
    gdk, glib,
    prelude::*,
    Align, Box as Row, Button, Label,
    Orientation::{Horizontal, Vertical},
};

fn label(text: &str, class: &str) -> Label {
    let l = Label::new(Some(text));
    l.set_xalign(0.);
    l.add_css_class(class);
    l
}
fn action(icon: &str, text: &str) -> (Button, Label) {
    let b = Button::new();
    let row = Row::new(Horizontal, 10);
    row.set_halign(Align::Center);
    let image = gtk::Image::from_icon_name(icon);
    image.set_pixel_size(23);
    row.append(&image);
    let caption = Label::new(Some(text));
    row.append(&caption);
    b.set_child(Some(&row));
    (b, caption)
}
fn qr(data: &str) -> Result<gdk::Texture> {
    let mut child = Command::new("qrencode")
        .args(["-t", "PNG", "-s", "6", "-m", "4", "-o", "-"])
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .spawn()?;
    child.stdin.take().unwrap().write_all(data.as_bytes())?;
    let out = child.wait_with_output()?;
    if !out.status.success() {
        return Err("qrencode".into());
    }
    Ok(gdk::Texture::from_bytes(&glib::Bytes::from_owned(
        out.stdout,
    ))?)
}
mod logo;
pub fn error(msg: &str) {
    if gtk::init().is_err() {
        return;
    }
    let d = gtk::AlertDialog::builder()
        .message(crate::tr(
            "Не удалось запустить hypremote",
            "Couldn’t start hypremote",
        ))
        .detail(msg)
        .build();
    let loop_ = glib::MainLoop::new(None, false);
    let quit = loop_.clone();
    d.choose(
        None::<&gtk::Window>,
        None::<&gtk::gio::Cancellable>,
        move |_| quit.quit(),
    );
    loop_.run();
}
pub fn show(
    addr: Ipv4Addr,
    pin: String,
    state: ReceiverState,
    socket: Socket,
    prefs: settings::Shared,
) -> Result<()> {
    glib::set_prgname(Some("hypremote"));
    gtk::init()?;
    gtk::gio::resources_register_include!("icons.gresource")?;
    gtk::IconTheme::for_display(&gdk::Display::default().unwrap())
        .add_resource_path("/hypremote/icons");
    let css = gtk::CssProvider::new();

    gtk::style_context_add_provider_for_display(
        &gdk::Display::default().unwrap(),
        &css,
        gtk::STYLE_PROVIDER_PRIORITY_APPLICATION,
    );
    let base = gtk::CssProvider::new();
    base.load_from_string(&palette::base());
    gtk::style_context_add_provider_for_display(
        &gdk::Display::default().unwrap(),
        &base,
        gtk::STYLE_PROVIDER_PRIORITY_APPLICATION,
    );
    let win = gtk::Window::builder()
        .title("hypremote")
        .icon_name("hypremote")
        .default_width(928)
        .default_height(590)
        .build();
    let header = gtk::HeaderBar::new();
    win.settings().set_property("gtk-cursor-blink-time", 850i32);
    header.set_show_title_buttons(false);
    let quit = Button::from_icon_name("hr-close-symbolic");
    quit.add_css_class("dismiss");
    let owner = win.downgrade();
    quit.connect_clicked(move |_| {
        if let Some(window) = owner.upgrade() {
            window.close()
        }
    });
    header.pack_end(&quit);
    header.set_title_widget(Some(&Label::new(None)));
    header.pack_start(&label("hypremote", "brand"));
    win.set_titlebar(Some(&header));
    let loop_ = glib::MainLoop::new(None, false);
    let stop = loop_.clone();
    win.connect_close_request(move |_| {
        stop.quit();
        glib::Propagation::Proceed
    });

    // Rebuild only the translated controls. Keep the Wayland window and receiver alive.
    let mut reopen = false;
    loop {
        let choice = prefs.lock().unwrap().language;
        crate::language::set(choice);
        quit.set_tooltip_text(Some(crate::tr("Закрыть", "Close")));
        let socket = socket.clone();
        let state = state.clone();
        let pin = pin.clone();
        let root = Row::new(Vertical, 18);
        root.set_margin_start(24);
        root.set_margin_end(24);
        root.set_margin_bottom(24);
        let (_gear, _buttons, _switch, mut update) =
            preferences::setup(&header, &win, &root, prefs.clone(), &css, loop_.clone());
        update();
        let stage = Row::new(Horizontal, 36);
        stage.set_vexpand(true);
        stage.add_css_class("stage");
        let center = Row::new(Vertical, 0);
        center.set_valign(Align::Center);
        center.set_vexpand(true);
        center.append(&stage);
        let scroller = gtk::ScrolledWindow::builder()
            .child(&center)
            .min_content_height(356)
            .propagate_natural_width(false)
            .build();
        root.append(&scroller);
        scroller.set_vexpand(true);
        let info = Row::new(Vertical, 16);
        info.set_hexpand(true);
        info.set_valign(Align::Center);
        stage.append(&info);
        let status = Row::new(Horizontal, 7);
        status.add_css_class("status");
        let indicator = gtk::Image::new();
        indicator.set_pixel_size(18);
        let status_text = label("", "badge");
        status.append(&indicator);
        status.append(&status_text);
        status.set_halign(Align::Start);
        let title = label("", "title");
        title.set_wrap_mode(gtk::pango::WrapMode::WordChar);
        let body = label("", "body");
        body.set_wrap(true);
        body.set_max_width_chars(34);
        title.set_wrap(true);
        info.append(&status);
        info.append(&title);
        info.append(&body);
        let (main, caption) = action(
            "hr-qr_code_2-symbolic",
            crate::tr("Новый QR-код", "New QR code"),
        );
        main.set_halign(Align::Start);
        main.add_css_class("primary");
        main.set_margin_top(10);
        info.append(&main);
        let stack = gtk::Stack::new();
        stack.set_size_request(320, 320);
        stack.set_hexpand(true);
        stack.set_overflow(gtk::Overflow::Hidden);
        stack.set_valign(Align::Center);
        stack.add_css_class("art");
        stack.add_named(&logo::art(prefs.lock().unwrap().logo_path()), Some("logo"));
        let picture = gtk::Picture::new();

        picture.set_halign(Align::Center);
        picture.set_valign(Align::Center);
        picture.set_hexpand(false);
        stack.set_hhomogeneous(false);
        stack.set_vhomogeneous(false);
        let qrbox = gtk::Overlay::new();
        qrbox.set_child(Some(&logo::ornament()));
        let plate = Row::new(Vertical, 0);
        plate.set_halign(Align::Center);
        plate.set_valign(Align::Center);
        plate.add_css_class("plate");
        plate.append(&picture);
        plate.set_overflow(gtk::Overflow::Hidden);
        qrbox.add_overlay(&plate);
        stack.add_named(&qrbox, Some("qr"));
        stage.prepend(&stack);
        let bottom = Row::new(Horizontal, 4);
        root.append(&bottom);
        let copy = Button::new();
        copy.add_css_class("address");
        copy.set_hexpand(true);
        let line = Row::new(Horizontal, 16);
        let desktop = gtk::Image::from_icon_name("hr-computer-symbolic");
        desktop.add_css_class("device");
        desktop.set_pixel_size(24);
        line.append(&desktop);
        let fields = Row::new(Vertical, 1);
        fields.set_hexpand(true);
        let hint = label(crate::tr("IP компьютера", "Computer IP"), "hint");
        fields.append(&hint);
        let ip_label = label("", "ip");
        fields.append(&ip_label);
        line.append(&fields);
        let duplicate = gtk::Image::from_icon_name("hr-content_copy-symbolic");
        duplicate.set_pixel_size(21);
        duplicate.add_css_class("copy");
        line.append(&duplicate);
        copy.set_child(Some(&line));
        copy.set_tooltip_text(Some(crate::tr("Скопировать IP", "Copy IP")));
        copy.connect_clicked(move |b| {
            b.clipboard().set_text(&addr.to_string());
            hint.set_text(crate::tr("Скопировано", "Copied"));
            duplicate.set_icon_name(Some("hr-check-symbolic"));
            let icon = duplicate.clone();
            let h = hint.clone();
            glib::timeout_add_local_once(Duration::from_millis(1500), move || {
                icon.set_icon_name(Some("hr-content_copy-symbolic"));
                h.set_text(crate::tr("IP компьютера", "Computer IP"))
            });
        });
        bottom.append(&copy);
        let (pause, pc) = action("hr-pause-symbolic", crate::tr("Пауза", "Pause"));
        pause.add_css_class("pause");
        pause.set_valign(Align::Fill);
        bottom.append(&pause);
        let shared = state.clone();
        pause.connect_clicked(move |_| {
            let mut mode = shared.lock().unwrap();
            if matches!(*mode, Mode::Paused) {
                *mode = Mode::Ready;
            } else if !matches!(*mode, Mode::Error(_)) {
                *mode = Mode::Paused;
                if let Some(s) = socket.lock().unwrap().as_ref() {
                    let _ = s.shutdown(std::net::Shutdown::Both);
                }
            }
        });
        let shared = state.clone();
        main.connect_clicked(move |_| {
            let mut mode = shared.lock().unwrap();
            match *mode {
                Mode::Ready => {
                    *mode =
                        identity::secret().map_or_else(|e| Mode::Error(e.to_string()), Mode::pair)
                }
                Mode::Pair(..) => *mode = Mode::Ready,
                _ => {}
            }
        });
        #[cfg(test)]
        let controls = (main.clone(), pause.clone(), state.clone());
        let hotkeys = gtk::EventControllerKey::new();
        let shortcut = pause.downgrade();
        hotkeys.connect_key_pressed(move |_, key, _, mods| {
            if mods == gdk::ModifierType::CONTROL_MASK && key == gdk::Key::space {
                if let Some(b) = shortcut.upgrade().filter(|b| b.is_sensitive()) {
                    b.emit_clicked();
                    return glib::Propagation::Stop;
                }
            }
            glib::Propagation::Proceed
        });
        win.add_controller(hotkeys.clone());
        let mut vertical = None;
        let mut previous = None;
        let display = prefs.clone();
        let mut render = move || {
            let tall = scroller.width() > 0
                && (scroller.width() < 724 || scroller.height() > scroller.width() * 4 / 5);
            let side = if tall {
                (scroller.height() - 330).clamp(300, 410)
            } else {
                (scroller.width() * 41 / 100)
                    .clamp(300, 470)
                    .min(scroller.height().max(300))
            };
            if stack.height_request() != side {
                stack.set_size_request(300, side)
            }
            let margin = ((scroller.width() - 1120) / 2).max(0);
            if stage.margin_start() != margin {
                stage.set_margin_start(margin);
                stage.set_margin_end(margin)
            }
            let narrow = scroller.width() > 0 && scroller.width() < 465;
            if narrow != bottom.has_css_class("small") {
                if narrow {
                    bottom.add_css_class("small");
                } else {
                    bottom.remove_css_class("small");
                }
                pc.set_visible(!narrow);
            }
            if vertical != Some(tall) {
                vertical = Some(tall);
                stage.set_orientation(if tall { Vertical } else { Horizontal });
                let align = if tall { Align::Center } else { Align::Start };
                stack.set_halign(Align::Fill);
                stack.set_hexpand(!tall);
                stage.set_spacing(if tall { 22 } else { 36 });
                status.set_halign(align);
                for w in [&title, &body] {
                    w.set_halign(align);
                    w.set_justify(if tall {
                        gtk::Justification::Center
                    } else {
                        gtk::Justification::Left
                    });
                }
                main.set_halign(align);
                if tall {
                    stage.reorder_child_after(&stack, None::<&gtk::Widget>);
                    stage.add_css_class("tall");
                } else {
                    stage.remove_css_class("tall");
                }
            }
            let current = {
                let mut mode = state.lock().unwrap();
                mode.expire(Instant::now());
                mode.clone()
            };
            let hide = display.lock().unwrap().hide_address;
            if previous
                .as_ref()
                .is_some_and(|(m, h)| m == &current && *h == hide)
            {
                return;
            }
            previous = Some((current.clone(), hide));
            ip_label.set_text(&if hide {
                "•••.•••.•••.•••".to_string()
            } else {
                addr.to_string()
            });
            let pair = matches!(current, Mode::Pair(..));
            let paused = matches!(current, Mode::Paused);
            let online = matches!(current, Mode::Online(_));
            status.set_css_classes(if online {
                &["status", "live"]
            } else if paused {
                &["status", "off"]
            } else {
                &["status"]
            });
            main.set_visible(pair || matches!(current, Mode::Ready));
            indicator.set_icon_name(Some(if online {
                "hr-lock-symbolic"
            } else if pair {
                "hr-qr_code_2-symbolic"
            } else if paused {
                "hr-pause-symbolic"
            } else {
                "hr-devices-symbolic"
            }));
            if paused {
                pause.add_css_class("resume")
            } else {
                pause.remove_css_class("resume")
            }
            pause.set_sensitive(!matches!(current, Mode::Error(_)));
            pause.set_tooltip_text(Some(if paused {
                crate::tr("Продолжить · Ctrl+Пробел", "Resume · Ctrl+Space")
            } else {
                crate::tr("Пауза · Ctrl+Пробел", "Pause · Ctrl+Space")
            }));
            pc.set_text(if paused {
                crate::tr("Продолжить", "Resume")
            } else {
                crate::tr("Пауза", "Pause")
            });
            let set_icon = |b: &Button, name: &str| {
                b.child()
                    .unwrap()
                    .first_child()
                    .unwrap()
                    .downcast::<gtk::Image>()
                    .unwrap()
                    .set_icon_name(Some(name));
            };
            set_icon(
                &pause,
                if paused {
                    "hr-play_arrow-symbolic"
                } else {
                    "hr-pause-symbolic"
                },
            );
            set_icon(
                &main,
                if pair {
                    "hr-close-symbolic"
                } else {
                    "hr-qr_code_2-symbolic"
                },
            );
            caption.set_text(if pair {
                crate::tr("Скрыть QR-код", "Hide QR code")
            } else {
                crate::tr("Новый QR-код", "New QR code")
            });
            stack.set_visible_child_name("logo");

            picture.set_paintable(None::<&gdk::Texture>);
            let (badge, headline, description) = match current {
            Mode::Pair(code, _) => match qr(&format!("MR2|{addr}|{pin}|{code}")) {
                Ok(texture) => {
                    picture.set_paintable(Some(&texture));

                    stack.set_visible_child_name("qr");
                    (crate::tr("Сопряжение", "Pairing"),crate::tr("Подключите\nтелефон", "Connect your\nphone"),crate::tr("Нажмите «Сканировать QR-код» на телефоне. Одноразовый код действует 3 минуты.", "Tap “Scan QR code” on your phone. This one-time code expires in 3 minutes.").into())
                }
                Err(_) => (
                    crate::tr("Ошибка", "Error"),
                    crate::tr("QR-код\nнедоступен", "QR code\nunavailable"),
                    crate::tr("Проверьте установку qrencode и создайте новый код.", "Check that qrencode is installed and generate a new code.").into(),
                ),
            },
            Mode::Ready => (
                crate::tr("В вашей сети", "On your network"),
                crate::tr("Подключите\nтелефон", "Connect your\nphone"),
                crate::tr("Откройте hypremote на телефоне. Для первого подключения создайте QR-код.", "Open hypremote on your phone. Generate a QR code to pair it for the first time.").into(),
            ),
            Mode::Online(ip) => (
                crate::tr("Защищённое соединение", "Secure connection"),
                crate::tr("Телефон\nподключён", "Phone\nconnected"),
                if hide {
                    crate::tr("Телефон управляет мышью и клавиатурой.", "Your phone controls the mouse and keyboard.").into()
                } else {
                    if crate::language::russian() { format!("Телефон с адресом {ip} управляет мышью и клавиатурой.") } else { format!("The phone at {ip} controls the mouse and keyboard.") }
                },
            ),
            Mode::Paused => (
                crate::tr("Пауза", "Pause"),
                crate::tr("Управление\nна паузе", "Control\npaused"),
                crate::tr("Подключения приостановлены. Продолжите, когда будете готовы.", "Connections are paused. Resume when you’re ready.").into(),
            ),
            Mode::Error(e) => (crate::tr("Ошибка", "Error"), crate::tr("Приёмник\nостановлен", "Receiver\nstopped"), e),
        };
            status_text.set_text(badge);
            title.set_text(headline);
            body.set_text(&description);
        };
        render();
        let timer = glib::timeout_add_local(Duration::from_millis(150), move || {
            update();
            render();
            glib::ControlFlow::Continue
        });
        fn pointers(widget: &gtk::Widget) {
            if widget.is::<Button>() || widget.is::<gtk::Scale>() {
                widget.set_cursor_from_name(Some("pointer"));
            }
            let mut next = widget.first_child();
            while let Some(child) = next {
                next = child.next_sibling();
                pointers(&child);
            }
        }
        pointers(win.upcast_ref());
        win.present();
        if reopen {
            _gear.emit_clicked();
            if win.width() < 820 {
                _buttons[0].emit_clicked();
            }
        }
        #[cfg(test)]
        {
            let _gear = _gear.clone();
            let w = win.clone();
            let mut step = 0;
            w.frame_clock().unwrap().connect_after_paint(|_| {
                if let Some(t) = PAINT.take() {
                    println!("paint {:?}", t.elapsed());
                }
            });
            glib::timeout_add_local(Duration::from_millis(865), move || {
                let (main, pause, state) = &controls;
                if reopen {
                    assert!(matches!(*state.lock().unwrap(), Mode::Online(_)));
                    assert_eq!(crate::language::russian(), choice == 1);
                    assert!(!w.titlebar().unwrap().is_sensitive());
                    w.close();
                    return glib::ControlFlow::Break;
                }
                let name = [
                    "desktop",
                    "desktop-qr",
                    "desktop-paused",
                    "desktop-online",
                    "desktop-settings",
                    "desktop-touch",
                    "desktop-keys",
                    "desktop-caelestia",
                ][step];
                let snapshot = gtk::Snapshot::new();
                gtk::WidgetPaintable::new(Some(&w)).snapshot(
                    &snapshot,
                    w.width() as f64,
                    w.height() as f64,
                );
                let texture = w
                    .renderer()
                    .unwrap()
                    .render_texture(snapshot.to_node().unwrap(), None);
                texture
                    .save_to_png(format!("../previews/{name}.png"))
                    .unwrap();
                match step {
                    0 => main.emit_clicked(),
                    1 => {
                        assert!(matches!(*state.lock().unwrap(), Mode::Pair(..)));
                        main.emit_clicked();
                        assert!(matches!(*state.lock().unwrap(), Mode::Ready));
                        pause.emit_clicked()
                    }
                    2 => {
                        assert!(matches!(*state.lock().unwrap(), Mode::Paused));
                        pause.emit_clicked();
                        assert!(matches!(*state.lock().unwrap(), Mode::Ready));
                        *state.lock().unwrap() = Mode::Online("192.168.1.23".parse().unwrap());
                    }
                    3 => {
                        _gear.emit_clicked();
                        if w.width() < 760 {
                            _buttons[0].emit_clicked();
                        }
                    }
                    4 => _buttons[1].emit_clicked(),
                    5 => _buttons[2].emit_clicked(),
                    6 => {
                        _buttons[0].emit_clicked();
                        _switch.set_active(true);
                    }
                    _ => {
                        let mut n = 0;
                        let sw = _switch.clone();
                        let window = w.clone();
                        glib::timeout_add_local(Duration::from_millis(233), move || {
                            if n == 8 {
                                fn find(
                                    widget: gtk::Widget,
                                    target: &str,
                                ) -> Option<gtk::ToggleButton> {
                                    if let Some(b) = widget.downcast_ref::<gtk::ToggleButton>() {
                                        if b.label().as_deref() == Some(target) {
                                            return Some(b.clone());
                                        }
                                    }
                                    let mut child = widget.first_child();
                                    while let Some(c) = child {
                                        child = c.next_sibling();
                                        if let Some(b) = find(c, target) {
                                            return Some(b);
                                        }
                                    }
                                    None
                                }
                                let target = crate::tr("English", "Русский");
                                find(window.child().unwrap(), target)
                                    .unwrap()
                                    .emit_clicked();
                                return glib::ControlFlow::Break;
                            }
                            TIMING.set(Some(Instant::now()));
                            sw.set_active(!sw.is_active());
                            n += 1;
                            glib::ControlFlow::Continue
                        });
                        return glib::ControlFlow::Break;
                    }
                }
                step += 1;
                glib::ControlFlow::Continue
            });
        }
        loop_.run();
        prefs.lock().unwrap().flush_pending(true);
        timer.remove();
        if prefs.lock().unwrap().language == choice {
            break;
        }
        win.remove_controller(&hotkeys);
        header.remove(&_gear);
        header.set_sensitive(true);
        reopen = true;
    }
    Ok(())
}

#[test]
#[ignore = "Requires a graphical session"]
fn preview_ui() {
    show(
        Ipv4Addr::new(192, 168, 1, 45),
        "0".repeat(64),
        Arc::new(std::sync::Mutex::new(Mode::Ready)),
        Default::default(),
        settings::Settings::load(None),
    )
    .unwrap();
}
