use super::*;
use crate::{palette, settings::*};

fn tile(page: &Row, title: &str, hint: &str, first: bool, last: bool) -> Row {
    let card = Row::new(Vertical, 8);
    card.add_css_class("pref");
    if first {
        card.add_css_class("first")
    }
    if last {
        card.add_css_class("last")
    }
    let line = Row::new(Horizontal, 10);
    let glyph = match title {
        "Чувствительность" | "Sensitivity" => "mouse",
        "Ускорение курсора" | "Pointer acceleration" => "speed",
        "Повтор Backspace" | "Repeat Backspace" => "keyboard",
        "Задержка до повтора" | "Repeat delay" => "timer",
        "Скорость удаления" | "Delete speed" => "speed",
        "Caelestia" => "palette",
        "Скрывать IP-адреса" | "Hide IP addresses" => "lock",
        _ => "tune",
    };
    let icon = gtk::Image::from_icon_name(&format!("hr-{glyph}-symbolic"));
    icon.set_pixel_size(22);
    icon.add_css_class("leading");
    let text = Row::new(Vertical, 4);
    text.set_hexpand(true);
    text.set_valign(Align::Center);
    let name = label(title, "caption");
    name.set_wrap(true);
    text.append(&name);
    if !hint.is_empty() {
        let l = label(hint, "hint");
        l.set_wrap(true);
        text.append(&l);
    }
    line.append(&text);
    line.prepend(&icon);
    card.append(&line);
    page.append(&card);
    line
}
fn block(line: &Row) -> Row {
    line.parent().unwrap().downcast().unwrap()
}
fn toggle(row: &Row, value: bool) -> gtk::ToggleButton {
    let sw = gtk::ToggleButton::new();
    sw.set_valign(Align::Center);
    sw.add_css_class("track");
    let thumb = gtk::DrawingArea::new();
    thumb.set_content_width(52);
    thumb.set_content_height(32);
    sw.set_child(Some(&thumb));
    let position = std::rc::Rc::new(std::cell::Cell::new(if value { 1.0f64 } else { 0. }));
    let current = position.clone();
    thumb.set_draw_func(move |view, c, w, h| {
        let t = current.get();
        let blend = |off: &str, on: &str| {
            #[allow(deprecated)]
            let color = |k: &str| view.style_context().lookup_color(k).unwrap();
            let a = color(off);
            let b = color(on);
            let mix = |a: f32, b: f32| a as f64 * (1. - t) + b as f64 * t;
            c.set_source_rgb(
                mix(a.red(), b.red()),
                mix(a.green(), b.green()),
                mix(a.blue(), b.blue()),
            );
        };
        let w = w as f64;
        let y = h as f64 / 2.;
        let pill = || {
            c.arc(
                w - y,
                y,
                15.,
                -std::f64::consts::FRAC_PI_2,
                std::f64::consts::FRAC_PI_2,
            );
            c.arc(
                y,
                y,
                15.,
                std::f64::consts::FRAC_PI_2,
                3. * std::f64::consts::FRAC_PI_2,
            );
            c.close_path();
        };
        pill();
        blend("hrsurfaceContainer", "hrprimary");
        let _ = c.fill_preserve();
        blend("hroutline", "hrprimary");
        c.set_line_width(2.);
        let _ = c.stroke();
        c.translate(y + (w - 2. * y) * t, y);
        c.scale(1. + 0.16 * (std::f64::consts::PI * t).sin(), 1.);
        blend("hroutline", "hronPrimary");
        c.arc(0., 0., 12., 0., std::f64::consts::TAU);
        let _ = c.fill();
        blend("hrsurfaceContainer", "hrprimary");
        c.set_line_width(1.9);
        c.set_line_cap(gtk::cairo::LineCap::Round);
        c.move_to(-4. - t, 4. - 4. * t);
        c.line_to(-1.5 * t, 4. * t);
        c.line_to(4. + t, -4.);
        c.move_to(-4. + 2.5 * t, -4. + 8. * t);
        c.line_to(4. - 5.5 * t, 4.);
        let _ = c.stroke();
    });
    if let Some(name) = row
        .last_child()
        .and_then(|v| v.first_child())
        .and_then(|v| v.downcast::<Label>().ok())
    {
        sw.update_property(&[gtk::accessible::Property::Label(name.text().as_str())]);
    }
    sw.set_active(value);
    let generation = std::rc::Rc::new(std::cell::Cell::new(0u64));
    sw.connect_toggled(move |b| {
        let target = if b.is_active() { 1. } else { 0. };
        let start = position.get();
        let id = generation.get() + 1;
        generation.set(id);
        if !b.is_mapped() || !b.settings().is_gtk_enable_animations() {
            position.set(target);
            thumb.queue_draw();
            return;
        }
        let generation = generation.clone();
        let position = position.clone();
        let time = Instant::now();
        thumb.add_tick_callback(move |v, _| {
            if generation.get() != id {
                return glib::ControlFlow::Break;
            }
            let t = (time.elapsed().as_secs_f64() / 0.215).min(1.);
            position.set(start + (target - start) * t * t * (3. - 2. * t));
            v.queue_draw();
            if t >= 1. {
                glib::ControlFlow::Break
            } else {
                glib::ControlFlow::Continue
            }
        });
    });
    let tile = block(row);
    tile.add_css_class("switch-row");
    tile.set_cursor_from_name(Some("pointer"));
    let layer = gtk::Overlay::new();
    let contents = Row::new(Horizontal, 10);
    while let Some(w) = row.first_child() {
        row.remove(&w);
        contents.append(&w);
    }
    contents.append(&sw);
    contents.set_margin_start(16);
    contents.set_margin_end(16);
    contents.set_margin_top(16);
    contents.set_margin_bottom(16);
    layer.set_child(Some(&contents));
    layer.set_hexpand(true);
    row.append(&layer);
    tile.set_overflow(gtk::Overflow::Hidden);
    let wave = gtk::DrawingArea::new();
    wave.set_can_target(false);
    layer.add_overlay(&wave);
    let pulse = std::rc::Rc::new(std::cell::Cell::new((0., 0., 1.0f64)));
    let state = pulse.clone();
    wave.set_draw_func(move |v, c, w, h| {
        let (x, y, t) = state.get();
        if t >= 1. {
            return;
        }
        #[allow(deprecated)]
        let rgb = v.style_context().lookup_color("hrprimary").unwrap();
        let source = |a| {
            c.set_source_rgba(
                rgb.red().into(),
                rgb.green().into(),
                rgb.blue().into(),
                a * (1. - t),
            )
        };
        let radius = (w as f64).hypot(h as f64) * (1. - (1. - t).powi(3));
        c.arc(x, y, radius, 0., std::f64::consts::TAU);
        c.clip();
        source(0.19);
        let _ = c.paint();
        source(0.52);
        let mut seed = 123u32;
        for i in 0..(w * h / 28) {
            seed = seed.wrapping_mul(1664525).wrapping_add(1013904223);
            if (i + (t * 10.) as i32) % 3 == 0 {
                continue;
            }
            c.rectangle(
                (seed % w as u32) as f64,
                ((seed >> 16) % h as u32) as f64,
                1.3,
                1.3,
            );
        }
        let _ = c.fill();
    });
    let press = gtk::GestureClick::new();
    press.set_propagation_phase(gtk::PropagationPhase::Capture);
    let epoch = std::rc::Rc::new(std::cell::Cell::new(0u64));
    press.connect_pressed(move |_, _, x, y| {
        if !wave.settings().is_gtk_enable_animations() {
            return;
        }
        let id = epoch.get() + 1;
        epoch.set(id);
        let epoch = epoch.clone();
        let pulse = pulse.clone();
        let start = Instant::now();
        wave.add_tick_callback(move |v, _| {
            if epoch.get() != id {
                return glib::ControlFlow::Break;
            }
            let t = start.elapsed().as_secs_f64() / 0.32;
            pulse.set((x, y, t));
            v.queue_draw();
            if t >= 1. {
                glib::ControlFlow::Break
            } else {
                glib::ControlFlow::Continue
            }
        });
    });
    tile.add_controller(press);
    let click = gtk::GestureClick::new();
    let target = sw.downgrade();
    click.connect_released(move |g, _, x, y| {
        if let Some(b) = target.upgrade() {
            if let Some(hit) = g
                .widget()
                .and_then(|w| w.pick(x, y, gtk::PickFlags::DEFAULT))
            {
                if hit != b && !hit.is_ancestor(&b) {
                    b.set_active(!b.is_active());
                }
            }
        }
    });
    tile.add_controller(click);

    sw
}

pub(super) fn setup(
    header: &gtk::HeaderBar,
    win: &gtk::Window,
    root: &Row,
    prefs: Shared,
    css: &gtk::CssProvider,
    rebuild: glib::MainLoop,
) -> (
    Button,
    Vec<gtk::ToggleButton>,
    gtk::ToggleButton,
    impl FnMut(),
) {
    let overlay = gtk::Overlay::new();
    overlay.set_child(Some(root));
    win.set_child(Some(&overlay));
    let shade = Row::new(Vertical, 0);
    shade.add_css_class("shade");
    let reveal = gtk::Revealer::builder()
        .transition_type(gtk::RevealerTransitionType::Crossfade)
        .transition_duration(240)
        .child(&shade)
        .build();
    reveal.set_can_target(false);
    overlay.add_overlay(&reveal);
    let gear = Button::from_icon_name("hr-settings-symbolic");
    gear.add_css_class("gear");
    gear.set_tooltip_text(Some(crate::tr("Настройки · Ctrl+,", "Settings · Ctrl+,")));
    header.pack_end(&gear);
    let container = Row::new(Horizontal, 24);
    container.add_css_class("dialog");
    container.set_vexpand(true);
    shade.append(&container);
    let sidebar = Row::new(Vertical, 6);
    sidebar.add_css_class("sidebar");
    let search = gtk::SearchEntry::new();
    search.set_placeholder_text(Some(crate::tr("Поиск настроек", "Search settings")));
    search.add_css_class("entry");
    search.set_search_delay(60);
    let index = label(crate::tr("Настройки", "Settings"), "index");
    sidebar.append(&index);
    sidebar.append(&search);
    let left = gtk::ScrolledWindow::builder()
        .child(&sidebar)
        .min_content_width(240)
        .hscrollbar_policy(gtk::PolicyType::Never)
        .build();
    container.append(&left);
    let content = gtk::Stack::builder()
        .hexpand(true)
        .transition_type(gtk::StackTransitionType::Crossfade)
        .transition_duration(140)
        .build();
    let right = Row::new(Vertical, 12);
    right.add_css_class("detail");
    let top = Row::new(Horizontal, 8);
    top.add_css_class("top");
    let heading = label(crate::tr("Внешний вид", "Appearance"), "heading");
    heading.set_wrap(true);
    heading.set_hexpand(true);
    let close = Button::from_icon_name("hr-close-symbolic");
    close.add_css_class("dismiss");
    close.set_tooltip_text(Some(crate::tr("Закрыть настройки", "Close settings")));
    top.append(&heading);
    top.append(&close);
    right.append(&top);
    right.append(&content);
    content.set_vexpand(true);
    container.append(&right);

    let entries = [
        (
            crate::tr("Внешний вид", "Appearance"),
            crate::tr("Тема и язык", "Theme and language"),
            "hr-palette-symbolic",
            crate::tr(
                "язык русский английский language цвета оформление caelestia тёмная светлая акцент ip адреса приватность скрывать",
                "language english russian язык colors colours appearance caelestia dark light accent ip addresses privacy hide",
            ),
        ),
        (
            crate::tr("Тачпад", "Touchpad"),
            crate::tr("Скорость и ускорение", "Speed and acceleration"),
            "hr-touchpad_mouse-symbolic",
            crate::tr(
                "ускорение мышь чувствительность",
                "acceleration mouse sensitivity pointer",
            ),
        ),
        (
            crate::tr("Клавиатура", "Keyboard"),
            crate::tr("Повтор Backspace", "Repeat Backspace"),
            "hr-keyboard-symbolic",
            crate::tr(
                "скорость задержка удаление клавиши",
                "speed delay delete keys repeat",
            ),
        ),
    ];
    let mut buttons: Vec<gtk::ToggleButton> = vec![];
    let mut panels = vec![];
    let mut groups = vec![];
    let narrow = std::rc::Rc::new(std::cell::Cell::new(false));
    let up = Button::from_icon_name("hr-arrow_back-symbolic");
    up.add_css_class("dismiss");
    up.set_tooltip_text(Some(crate::tr("Все настройки", "All settings")));
    up.set_visible(false);
    top.prepend(&up);
    let list_title = Row::new(Horizontal, 4);
    let list_name = label(crate::tr("Настройки", "Settings"), "heading");
    list_name.set_hexpand(true);
    list_title.append(&list_name);
    let dismiss = Button::from_icon_name("hr-close-symbolic");
    dismiss.add_css_class("dismiss");
    dismiss.set_tooltip_text(Some(crate::tr("Закрыть настройки", "Close settings")));
    list_title.append(&dismiss);
    sidebar.prepend(&list_title);
    list_title.set_visible(false);
    let back_to_list = left.downgrade();
    let detail = right.downgrade();
    up.connect_clicked(move |_| {
        if let (Some(list), Some(detail)) = (back_to_list.upgrade(), detail.upgrade()) {
            detail.set_visible(false);
            list.set_visible(true)
        }
    });
    for (i, (name, desc, icon, _)) in entries.iter().enumerate() {
        if i != 2 {
            let l = label(
                if i == 0 {
                    crate::tr("Интерфейс", "Interface")
                } else {
                    crate::tr("Управление", "Controls")
                },
                "section",
            );
            sidebar.append(&l);
            groups.push(l);
        }
        let b = gtk::ToggleButton::new();
        if let Some(first) = buttons.first() {
            b.set_group(Some(first))
        }
        b.add_css_class("nav");
        if i != 2 {
            b.add_css_class("first")
        }
        if i != 1 {
            b.add_css_class("last")
        }
        let row = Row::new(Horizontal, 12);
        let img = gtk::Image::from_icon_name(icon);
        img.set_pixel_size(22);
        row.append(&img);
        let copy = Row::new(Vertical, 4);
        copy.append(&label(name, "caption"));
        copy.append(&label(desc, "hint"));
        row.append(&copy);

        b.set_tooltip_text(Some(name));
        b.set_child(Some(&row));
        sidebar.append(&b);
        let page = Row::new(Vertical, 3);
        page.add_css_class("page");

        page.append(&label(
            [
                crate::tr("Тема приложения", "App theme"),
                crate::tr("Движение курсора", "Pointer movement"),
                crate::tr("Удаление текста", "Text deletion"),
            ][i],
            "section",
        ));
        let scroller = gtk::ScrolledWindow::builder()
            .child(&page)
            .hscrollbar_policy(gtk::PolicyType::Never)
            .build();
        scroller.add_css_class("panel");
        content.add_named(&scroller, Some(name));
        let target = content.clone();
        let title = *name;
        let heading = heading.clone();
        b.connect_toggled(move |b| {
            if b.is_active() {
                heading.set_text(title);
                target.set_visible_child_name(title)
            }
        });
        let list = left.downgrade();
        let panel = right.downgrade();
        let single = narrow.clone();
        b.connect_clicked(move |_| {
            if single.get() {
                if let (Some(list), Some(panel)) = (list.upgrade(), panel.upgrade()) {
                    list.set_visible(false);
                    panel.set_visible(true)
                }
            }
        });
        buttons.push(b);
        panels.push(page);
    }
    buttons[0].set_active(true);
    let empty = Row::new(Vertical, 10);
    empty.set_margin_top(32);
    empty.append(&gtk::Image::from_icon_name("hr-search-symbolic"));
    let msg = label(
        crate::tr("Настройки не найдены", "No settings found"),
        "caption",
    );
    msg.set_halign(Align::Center);
    empty.append(&msg);
    empty.set_visible(false);
    sidebar.append(&empty);
    let nav = buttons.clone();

    search.connect_search_changed(move |s| {
        let q = s.text().trim().to_lowercase();
        let mut first = None;
        for (i, (title, desc, _, keys)) in entries.iter().enumerate() {
            let found = format!("{title} {desc} {keys}").to_lowercase().contains(&q);
            nav[i].set_visible(found);
            if found && first.is_none() {
                first = Some(i)
            }
        }
        groups[0].set_visible(nav[0].property::<bool>("visible"));
        groups[1]
            .set_visible(nav[1].property::<bool>("visible") || nav[2].property::<bool>("visible"));
        empty.set_visible(first.is_none());
        if let Some(i) = first {
            if !nav
                .iter()
                .any(|b| b.is_active() && b.property::<bool>("visible"))
            {
                nav[i].set_active(true)
            }
            let active = nav.iter().position(|b| b.is_active()).unwrap_or(i);
            content.set_visible_child_name(entries[active].0);
        }
    });
    let layer = reveal.clone();
    let home = root.clone();
    let bar = header.downgrade();
    let focus = search.clone();
    let window = win.downgrade();

    let single = narrow.clone();
    let l = left.clone();
    let r = right.clone();
    let title = list_title.clone();
    let arrow = up.clone();
    let layout = std::rc::Rc::new(move |w: i32, reset: bool| {
        let compact = w < 820;
        if reset || compact != single.get() {
            single.set(compact);
            l.set_visible(true);
            l.set_hexpand(compact);
            l.set_width_request(if compact {
                240
            } else {
                (w / 4).clamp(240, 320)
            });
            r.set_visible(!compact);
            title.set_visible(compact);
            index.set_visible(!compact);
            arrow.set_visible(compact);
        }
    });
    let arrange = layout.clone();
    gear.connect_clicked(move |b| {
        let open = !layer.reveals_child();
        if let Some(header) = bar.upgrade() {
            header.set_sensitive(!open);
        }
        home.set_sensitive(!open);
        layer.set_can_target(open);
        if open {
            if let Some(w) = window.upgrade() {
                arrange(w.width(), true);
            }
            layer.set_transition_duration(155);
            layer.set_reveal_child(true);

            focus.grab_focus();
        } else {
            layer.set_transition_duration(110);
            layer.set_reveal_child(false);
            focus.set_text("");
            b.grab_focus();
        }
    });
    let exit = gear.downgrade();
    dismiss.connect_clicked(move |_| {
        if let Some(g) = exit.upgrade() {
            g.emit_clicked()
        }
    });
    let toggle_page = gear.downgrade();
    close.connect_clicked(move |_| {
        if let Some(g) = toggle_page.upgrade() {
            g.emit_clicked()
        }
    });
    let layer = reveal.clone();
    let key = gtk::EventControllerKey::new();
    let back = gear.clone();
    let detail = right.downgrade();
    key.connect_key_pressed(move |_, k, _, mods| {
        if k == gdk::Key::comma && mods == gdk::ModifierType::CONTROL_MASK {
            back.emit_clicked();
            return glib::Propagation::Stop;
        }
        if k == gdk::Key::Escape && layer.reveals_child() {
            if narrow.get() && detail.upgrade().is_some_and(|r| r.is_visible()) {
                up.emit_clicked()
            } else if search.text().is_empty() {
                back.emit_clicked()
            } else {
                search.set_text("")
            }
            return glib::Propagation::Stop;
        }
        glib::Propagation::Proceed
    });
    overlay.add_controller(key);
    let (theme, dynamic, accent, values) = {
        let s = prefs.lock().unwrap();
        (s.theme, s.caelestia, s.accent, s.values)
    };
    let appearance = &panels[0];
    let theme_row = Row::new(Horizontal, 6);
    theme_row.set_homogeneous(true);
    appearance.append(&theme_row);
    let mut options = Vec::new();
    for (i, name) in [
        crate::tr("Тёмная", "Dark"),
        crate::tr("Светлая", "Light"),
        crate::tr("Чёрная", "Black"),
    ]
    .iter()
    .enumerate()
    {
        let b = gtk::ToggleButton::new();
        if i > 0 {
            b.set_group(options.first())
        }
        b.add_css_class("choice");
        b.set_tooltip_text(Some(if i == 2 {
            crate::tr("Чисто чёрная", "Pure black")
        } else {
            name
        }));
        let body = Row::new(Vertical, 8);
        let sample = Row::new(Vertical, 5);
        sample.add_css_class("mini");
        sample.add_css_class(["dark", "light", "black"][i]);
        let bar = Row::new(Horizontal, 4);
        for class in ["point", "point", "point"] {
            let dot = Row::new(Horizontal, 0);
            dot.add_css_class(class);
            bar.append(&dot)
        }
        sample.append(&bar);
        let pane = Row::new(Horizontal, 5);
        let marker = Row::new(Vertical, 0);
        marker.add_css_class("mini-accent");
        pane.append(&marker);
        let lines = Row::new(Vertical, 5);
        lines.set_hexpand(true);
        for pad in [0, 14] {
            let line = Row::new(Horizontal, 0);
            line.add_css_class("mini-line");
            line.set_margin_end(pad);
            lines.append(&line)
        }
        lines.set_valign(Align::Center);
        pane.append(&lines);
        sample.append(&pane);
        body.append(&sample);
        let title = Row::new(Horizontal, 4);
        title.set_halign(Align::Center);
        let mark = gtk::Image::from_icon_name("hr-check-symbolic");
        mark.set_visible(i == theme);
        let check = mark.clone();
        b.connect_toggled(move |b| check.set_visible(b.is_active()));
        title.append(&mark);
        title.append(&label(name, "mode"));
        body.append(&title);
        b.set_child(Some(&body));
        b.set_active(i == theme);
        theme_row.append(&b);
        options.push(b);
    }
    theme_row.set_margin_bottom(14);
    let system = tile(appearance, "Caelestia", "", true, false);
    let detail = label("", "hint");
    detail.set_wrap(true);
    system
        .last_child()
        .unwrap()
        .downcast::<Row>()
        .unwrap()
        .append(&detail);
    let auto = toggle(&system, dynamic);
    let accent_row = tile(
        appearance,
        crate::tr("Цвет темы", "Theme color"),
        crate::tr(
            "Выберите акцент или введите HEX-код",
            "Choose an accent or enter a hex code",
        ),
        false,
        true,
    );
    let swatches = gtk::FlowBox::builder()
        .selection_mode(gtk::SelectionMode::None)
        .max_children_per_line(6)
        .min_children_per_line(1)
        .halign(Align::Start)
        .column_spacing(6)
        .build();
    let mut base = None;
    let mut dots = vec![];
    for (i, name) in [
        crate::tr("Голубой", "Sky blue"),
        crate::tr("Сиреневый", "Lilac"),
        crate::tr("Мятный", "Mint"),
        crate::tr("Розовый", "Pink"),
        crate::tr("Персиковый", "Peach"),
        crate::tr("Зелёный", "Green"),
    ]
    .iter()
    .enumerate()
    {
        let b = gtk::ToggleButton::new();
        b.set_tooltip_text(Some(name));
        b.add_css_class("swatch");
        b.add_css_class(&format!("s{i}"));
        if base.is_none() {
            base = Some(b.clone())
        } else {
            b.set_group(base.as_ref())
        }
        b.set_active(i == accent);
        dots.push(b.clone());
        swatches.insert(&b, -1);
    }
    block(&accent_row).append(&swatches);
    let hex = gtk::Entry::builder()
        .placeholder_text(crate::tr("HEX-цвет", "Hex color"))
        .max_length(7)
        .secondary_icon_name("object-select-symbolic")
        .build();
    hex.add_css_class("hex");
    hex.set_secondary_icon_tooltip_text(Some(crate::tr("Применить цвет", "Apply color")));
    block(&accent_row).append(&hex);
    appearance.append(&label(
        crate::tr("Язык приложения", "App language"),
        "section",
    ));
    let languages = Row::new(Horizontal, 6);
    languages.set_homogeneous(true);
    let mut group = Vec::new();
    for (index, name) in [crate::tr("Системный", "System"), "Русский", "English"]
        .iter()
        .enumerate()
    {
        let button = gtk::ToggleButton::with_label(name);
        button.add_css_class("choice");
        button.set_group(group.first());
        button.set_active(prefs.lock().unwrap().language == index);
        let model = prefs.clone();
        let refresh = rebuild.clone();
        button.connect_toggled(move |b| {
            if b.is_active() {
                let mut s = model.lock().unwrap();
                if s.language != index {
                    s.language = index;
                    s.save();
                    refresh.quit();
                }
            }
        });
        languages.append(&button);
        group.push(button);
    }
    appearance.append(&languages);
    appearance.append(&label(crate::tr("Главное окно", "Main window"), "section"));
    let privacy = tile(
        appearance,
        crate::tr("Скрывать IP-адреса", "Hide IP addresses"),
        crate::tr(
            "Маскировать адреса на экране. QR-код по-прежнему содержит адрес ПК.",
            "Mask addresses on screen. The QR code still contains your computer’s address.",
        ),
        true,
        true,
    );
    let private = toggle(&privacy, prefs.lock().unwrap().hide_address);
    let local = prefs.clone();
    private.connect_toggled(move |b| {
        let mut settings = local.lock().unwrap();
        settings.hide_address = b.is_active();
        settings.save();
    });
    let mut switches = vec![];
    let mut scales = vec![];
    for (i, name) in [
        crate::tr("Чувствительность", "Sensitivity"),
        crate::tr("Ускорение курсора", "Pointer acceleration"),
        crate::tr("Повтор Backspace", "Repeat Backspace"),
        crate::tr("Задержка до повтора", "Repeat delay"),
        crate::tr("Скорость удаления", "Delete speed"),
    ]
    .iter()
    .enumerate()
    {
        let line = tile(
            &panels[if i < 2 { 1 } else { 2 }],
            name,
            [
                "",
                crate::tr(
                    "Быстрый взмах перемещает курсор дальше",
                    "Swipe faster to move the pointer farther",
                ),
                crate::tr(
                    "Удалять символы при удержании",
                    "Keep deleting while the key is held",
                ),
                "",
                "",
            ][i],
            i == 0 || i == 2,
            i == 1 || i == 4,
        );
        let model = prefs.clone();
        if i == 1 || i == 2 {
            let b = toggle(&line, values[i] != 0);
            b.connect_toggled(move |b| model.lock().unwrap().set(i, b.is_active() as u32));
            switches.push((i, b));
        } else {
            let (lo, hi) = LIMITS[i];
            let step = if i == 3 { 25. } else { 1. };
            let adj =
                gtk::Adjustment::new(values[i] as f64, lo as f64, hi as f64, step, step * 5., 0.);
            let field = gtk::Entry::new();
            field.set_width_chars(4);
            field.set_max_width_chars(4);
            field.set_input_purpose(gtk::InputPurpose::Digits);
            field.set_text(&values[i].to_string());
            field.add_css_class("number");
            let box_ = Row::new(Horizontal, 2);
            let amount = if i == 0 { 5. } else { step };
            for (sign, delta) in [("−", -amount), ("+", amount)] {
                let btn = Button::with_label(sign);
                btn.set_focus_on_click(false);
                btn.add_css_class("increment");
                let target = adj.clone();
                btn.connect_clicked(move |_| target.set_value(target.value() + delta));
                box_.append(&btn);
                if delta < 0. {
                    box_.append(&field);
                }
            }
            line.append(&box_);
            let target = adj.clone();
            let commit = move |entry: &gtk::Entry| {
                if let Ok(n) = entry.text().trim().parse::<i32>() {
                    target.set_value((n as f64 / step).round() * step);
                }
                entry.set_text(&target.value().to_string());
                entry.select_region(0, 0);
            };
            let save = commit.clone();
            field.connect_activate(move |e| {
                save(e);
                if let Some(root) = e.root() {
                    root.set_focus(None::<&gtk::Widget>);
                }
            });
            let focus = gtk::EventControllerFocus::new();
            focus.connect_leave(move |ctrl| {
                if let Some(e) = ctrl.widget().and_downcast::<gtk::Entry>() {
                    commit(&e)
                }
            });
            field.add_controller(focus);
            let outside = gtk::GestureClick::new();
            outside.set_propagation_phase(gtk::PropagationPhase::Capture);
            let weak = field.downgrade();
            outside.connect_pressed(move |g, _, x, y| {
                if let (Some(e), Some(w)) = (weak.upgrade(), g.widget()) {
                    let focused =
                        e.has_focus() || e.state_flags().contains(gtk::StateFlags::FOCUS_WITHIN);
                    if focused
                        && !w
                            .pick(x, y, gtk::PickFlags::DEFAULT)
                            .is_some_and(|hit| hit == e || hit.is_ancestor(&e))
                    {
                        if let Some(root) = e.root() {
                            root.set_focus(None::<&gtk::Widget>);
                        }
                    }
                }
            });
            overlay.add_controller(outside);
            line.append(&label(
                [
                    "%",
                    "",
                    "",
                    crate::tr("мс", "ms"),
                    crate::tr("симв/с", "chars/s"),
                ][i],
                "hint",
            ));
            let reset = Button::from_icon_name("hr-restart_alt-symbolic");
            reset.add_css_class("dismiss");
            reset.set_tooltip_text(Some(crate::tr("По умолчанию", "Reset to default")));
            reset.set_sensitive(values[i] != DEFAULT[i]);
            let target = adj.clone();
            reset.connect_clicked(move |_| target.set_value(DEFAULT[i] as f64));
            line.append(&reset);
            let rail = gtk::Scale::new(Horizontal, Some(&adj));
            rail.set_draw_value(false);
            rail.set_round_digits(0);
            let frame = gtk::Overlay::new();
            frame.set_child(Some(&rail));
            let ink = gtk::DrawingArea::new();
            ink.set_can_target(false);
            frame.add_overlay(&ink);
            // Observe the press before GtkRange claims the drag sequence.
            let held = std::rc::Rc::new(std::cell::Cell::new(false));
            let monitor = gtk::EventControllerLegacy::new();
            monitor.set_propagation_phase(gtk::PropagationPhase::Capture);
            let down = held.clone();
            let redraw = ink.downgrade();
            monitor.connect_event(move |_, event| {
                use gdk::EventType::*;
                match event.event_type() {
                    ButtonPress | TouchBegin => down.set(true),
                    ButtonRelease | TouchEnd | TouchCancel | GrabBroken => down.set(false),
                    _ => return glib::Propagation::Proceed,
                }
                if let Some(v) = redraw.upgrade() {
                    v.queue_draw();
                }
                glib::Propagation::Proceed
            });
            rail.add_controller(monitor);
            let value = adj.clone();
            ink.set_draw_func(move |view, c, width, height| {
                use std::f64::consts::{FRAC_PI_2, TAU};
                let y = height as f64 / 2.;
                let end = width as f64 - 9.;
                let x = 9.
                    + (end - 9.) * (value.value() - value.lower())
                        / (value.upper() - value.lower());
                #[allow(deprecated)]
                let color = |k: &str| {
                    let rgb = view.style_context().lookup_color(k).unwrap();
                    c.set_source_rgb(rgb.red().into(), rgb.green().into(), rgb.blue().into());
                };
                for (left, edge, role) in [
                    (true, x - 8., "hrprimary"),
                    (false, x + 8., "hrsecondaryContainer"),
                ] {
                    if (left && edge <= 1.) || (!left && edge >= end + 8.) {
                        continue;
                    }
                    let _ = c.save();
                    if !left {
                        c.translate(width as f64, 0.);
                        c.scale(-1., 1.);
                    }
                    let stop = if left { edge } else { width as f64 - edge };
                    color(role);
                    c.rectangle(1., y - 8., stop - 1., 16.);
                    c.clip();
                    c.arc(9., y, 8., FRAC_PI_2, 3. * FRAC_PI_2);
                    c.arc(stop - 2., y - 6., 2., -FRAC_PI_2, 0.);
                    c.arc(stop - 2., y + 6., 2., 0., FRAC_PI_2);
                    let _ = c.fill();
                    let _ = c.restore();
                }
                let interval = match i {
                    0 => 25,
                    3 => 100,
                    _ => 5,
                };
                for n in (0..=hi).step_by(interval).filter(|n| *n >= lo) {
                    let dot = 9. + (end - 9.) * (n - lo) as f64 / (hi - lo) as f64;
                    if (dot - x).abs() > 10. {
                        color(if dot < x { "hronPrimary" } else { "hrprimary" });
                        c.arc(dot, y, 2., 0., TAU);
                        let _ = c.fill();
                    }
                }
                color("hrprimary");
                c.set_line_width(4.);
                c.set_line_cap(gtk::cairo::LineCap::Round);
                let size = if held.get() { 13. } else { 17. };
                c.move_to(x, y - size);
                c.line_to(x, y + size);
                let _ = c.stroke();
            });
            block(&line).append(&frame);
            adj.connect_value_changed(move |a| {
                let v = ((a.value() / step).round() * step) as u32;
                if a.value() != v as f64 {
                    a.set_value(v as f64);
                    return;
                }
                field.set_text(&v.to_string());
                ink.queue_draw();
                reset.set_sensitive(v != DEFAULT[i]);
                model.lock().unwrap().set(i, v);
            });
            scales.push((i, adj, block(&line)));
        }
    }
    for panel in &panels[1..] {
        let note = Row::new(Horizontal, 10);
        note.add_css_class("note");
        let glyph = gtk::Image::from_icon_name("hr-devices-symbolic");
        glyph.set_pixel_size(22);
        note.append(&glyph);
        let explain = label(
            crate::tr(
                "Изменения применятся к телефону при подключении.",
                "Changes apply when your phone connects.",
            ),
            "hint",
        );
        explain.set_wrap(true);
        note.append(&explain);
        panel.append(&note);
    }
    let version = label(concat!("hypremote  ", env!("CARGO_PKG_VERSION")), "hint");
    version.set_margin_start(16);
    version.set_margin_top(18);
    sidebar.append(&version);
    let failure = label(
        crate::tr("Не удалось сохранить настройки", "Couldn’t save settings"),
        "hint",
    );
    failure.set_wrap(true);
    sidebar.append(&failure);
    let provider = css.clone();
    let scheme = std::rc::Rc::new(std::cell::RefCell::new(palette::read()));
    let cache = scheme.clone();
    let model = prefs.clone();
    let field = hex.downgrade();
    let colors = block(&accent_row).downgrade();
    let modes = theme_row.downgrade();
    let scheme_tile = block(&system).downgrade();
    let refresh = std::rc::Rc::new(move || {
        let (mode, dynamic, accent) = {
            let s = model.lock().unwrap();
            (s.theme, s.caelestia, s.accent)
        };
        let current = cache.borrow();
        let system = dynamic && current.is_some();
        detail.set_text(if current.is_some() {
            crate::tr(
                "Использовать палитру обоев из Caelestia",
                "Use the Caelestia wallpaper palette",
            )
        } else {
            crate::tr(
                "Палитра не найдена. Используется тема hypremote.",
                "Palette not found. Using the hypremote theme.",
            )
        });
        if let Some(tile) = scheme_tile.upgrade() {
            if system {
                tile.add_css_class("last")
            } else {
                tile.remove_css_class("last")
            }
        }
        if let Some(card) = modes.upgrade() {
            card.set_sensitive(!system)
        }
        if let Some(card) = colors.upgrade() {
            card.set_visible(!system)
        }
        if let Some(field) = field.upgrade() {
            field.set_text(&format!(
                "#{}",
                palette::accent(mode, accent).to_uppercase()
            ));
            field.remove_css_class("invalid");
        }
        provider.load_from_string(&palette::style(
            mode,
            accent,
            if dynamic { current.as_ref() } else { None },
        ));
        #[cfg(test)]
        if let Some(t) = TIMING.take() {
            PAINT.set(Some(t));
            println!("style {:?}", t.elapsed());
        }
    });
    refresh();
    let apply = refresh.clone();
    let model = prefs.clone();
    auto.connect_toggled(move |b| {
        model.lock().unwrap().caelestia = b.is_active();
        apply();
        model.lock().unwrap().save();
    });
    for (i, b) in options.iter().enumerate() {
        let apply = refresh.clone();
        let model = prefs.clone();
        b.connect_toggled(move |b| {
            if b.is_active() {
                model.lock().unwrap().theme = i;
                apply();
                model.lock().unwrap().save()
            }
        });
    }
    for (i, b) in dots.iter().enumerate() {
        let apply = refresh.clone();
        let model = prefs.clone();
        b.connect_toggled(move |b| {
            if b.is_active() {
                model.lock().unwrap().accent = i;
                apply();
                model.lock().unwrap().save()
            }
        });
    }
    let apply = refresh.clone();
    let model = prefs.clone();
    hex.connect_activate(move |e| {
        let raw = e.text();
        let raw = raw.trim().trim_start_matches('#');
        if raw.len() != 6 || !raw.bytes().all(|c| c.is_ascii_hexdigit()) {
            e.add_css_class("invalid");
            return;
        }
        for dot in &dots {
            dot.set_active(false)
        }
        model.lock().unwrap().accent = usize::from_str_radix(raw, 16).unwrap() + 6;
        apply();
        model.lock().unwrap().save();
    });
    hex.connect_icon_release(|e, _| e.emit_activate());
    let monitor = gtk::gio::File::for_path(palette::path())
        .monitor_file(
            gtk::gio::FileMonitorFlags::NONE,
            None::<&gtk::gio::Cancellable>,
        )
        .ok();
    if let Some(watch) = &monitor {
        let pending = std::rc::Rc::new(std::cell::Cell::new(false));
        watch.connect_changed(move |_, _, _, _| {
            if pending.replace(true) {
                return;
            }
            let apply = refresh.clone();
            let cache = scheme.clone();
            let queued = pending.clone();
            glib::timeout_add_local_once(Duration::from_millis(60), move || {
                queued.set(false);
                let next = palette::read();
                if *cache.borrow() != next {
                    cache.replace(next);
                    apply()
                }
            });
        });
    }
    let mut previous = None;
    let update = move || {
        let _keep = &monitor;

        let (values, failed) = {
            let mut s = prefs.lock().unwrap();
            s.flush_pending(false);
            (s.values, s.failed)
        };
        let size = (overlay.width(), overlay.height());
        if previous == Some((values, failed, size)) {
            return;
        }
        previous = Some((values, failed, size));
        if size.0 > 0 {
            layout(size.0, false)
        }
        let margin = ((size.0 - 1152) / 2).max(if size.0 < 820 { 4 } else { 12 });
        let vertical = ((size.1 - 820) / 2).max(8);
        container.set_margin_start(margin);
        container.set_margin_end(margin);
        container.set_margin_top(vertical);
        container.set_margin_bottom(vertical);
        failure.set_visible(failed);
        for (i, b) in &switches {
            b.set_active(values[*i] != 0)
        }
        for (i, a, card) in &scales {
            if *i >= 3 {
                card.set_sensitive(values[2] != 0)
            }
            if (a.value() - values[*i] as f64).abs() >= 1. {
                a.set_value(values[*i] as f64)
            }
        }
    };
    (gear, buttons, auto, update)
}
