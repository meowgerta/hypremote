use super::*;
use std::{cell::Cell, f64::consts::TAU, path::PathBuf, rc::Rc};

// Generated from Android's Shapes.kt by tests/export-shapes.sh.
const DATA: &[u8] = include_bytes!("../shapes.bin");
fn word(i: usize) -> u32 {
    u32::from_be_bytes(DATA[4 * i..4 * i + 4].try_into().unwrap())
}
fn number(i: usize) -> f64 {
    f32::from_bits(word(i)) as f64
}

struct Motion {
    at: Cell<u32>,
    paused: Cell<bool>,
    zoom: Cell<f64>,
    pressed: Cell<bool>,
}
fn label_for(a: &gtk::DrawingArea, paused: bool) {
    let text = if paused {
        crate::tr("Продолжить анимацию", "Resume animation")
    } else {
        crate::tr("Приостановить анимацию", "Pause animation")
    };
    a.update_property(&[gtk::accessible::Property::Label(text)]);
}
pub(super) fn art(file: Option<PathBuf>) -> gtk::DrawingArea {
    let count = word(0);
    let n = word(1) as usize;
    let step = word(2);
    let turn = word(3);
    let cycle = count * step;
    let saved = file
        .as_ref()
        .and_then(|p| std::fs::read_to_string(p).ok())
        .and_then(|s| s.parse::<u32>().ok());
    let state = Rc::new(Motion {
        at: Cell::new(saved.unwrap_or(0) % cycle),
        paused: Cell::new(saved.is_some()),
        zoom: Cell::new(1.),
        pressed: Cell::new(false),
    });
    let a = gtk::DrawingArea::new();
    a.set_focusable(true);
    a.set_cursor_from_name(Some("pointer"));
    label_for(&a, saved.is_some());
    let m = state.clone();
    let axes: Vec<_> = (0..n)
        .map(|i| (TAU * i as f64 / n as f64).sin_cos())
        .collect();
    a.set_draw_func(move |view, c, w, h| {
        let color = |role: &str| {
            #[allow(deprecated)]
            let rgb = view.style_context().lookup_color(role).unwrap();
            c.set_source_rgb(rgb.red() as f64, rgb.green() as f64, rgb.blue() as f64)
        };
        let t = m.at.get();
        let k = t / step;
        let mix = number(5 + count as usize * n + (t % step).saturating_sub(step - turn) as usize);
        let from = 5 + n * k as usize;
        let to = 5 + n * ((k + 1) % count) as usize;
        c.translate(w as f64 / 2., h as f64 / 2.);
        let span = w.min(h).min(440) as f64;
        let _ = c.save();
        orbit(view, c, span, Some(false));
        let scale = span * 0.76 / 220. * m.zoom.get();
        c.scale(scale, scale);
        color("hrprimaryContainer");
        let _ = c.save();
        c.rotate(mix * TAU / 4.);
        for (i, (y, x)) in axes.iter().enumerate() {
            let r = number(from + i) * (1. - mix) + number(to + (i + n / 4) % n) * mix;
            c.line_to(x * r, y * r);
        }
        c.close_path();
        let _ = c.fill();
        let _ = c.restore();
        c.scale(number(4), number(4));
        color("hronPrimaryContainer");
        // Same coordinates as the Android rendering of hm4.svg.
        let _ = c.save();
        c.arc(-0.275, 4.133, 55., 0., TAU);
        c.clip();
        let _ = c.paint_with_alpha(80. / 255.);
        let _ = c.restore();
        c.move_to(-64.075, 35.483);
        c.line_to(-64.075, -50.317);
        c.line_to(-48.377, -50.317);
        c.line_to(-48.377, -28.627);
        c.line_to(-49.336, -17.962);
        c.line_to(-48.377, -17.962);
        c.curve_to(-46.619, -20.758, -44.103, -23.035, -40.827, -24.793);
        c.curve_to(-37.472, -26.63, -33.797, -27.549, -29.803, -27.549);
        c.curve_to(-24.77, -27.549, -20.536, -26.51, -17.101, -24.433);
        c.curve_to(-13.666, -22.436, -11.109, -19.56, -9.431, -15.805);
        c.curve_to(-7.674, -12.051, -6.795, -7.617, -6.795, -2.504);
        c.line_to(-6.795, 35.483);
        c.line_to(-22.493, 35.483);
        c.line_to(-22.493, -0.587);
        c.curve_to(-22.493, -3.303, -23.012, -5.54, -24.051, -7.297);
        c.curve_to(-25.01, -9.135, -26.368, -10.533, -28.125, -11.491);
        c.curve_to(-29.803, -12.45, -31.8, -12.929, -34.117, -12.929);
        c.curve_to(-36.913, -12.929, -39.39, -12.13, -41.547, -10.533);
        c.curve_to(-43.703, -9.015, -45.381, -6.938, -46.579, -4.301);
        c.curve_to(-47.778, -1.665, -48.377, 1.251, -48.377, 4.446);
        c.line_to(-48.377, 35.483);
        c.line_to(-64.075, 35.483);
        c.close_path();
        c.move_to(-20.625, 35.515);
        c.line_to(-20.625, -13.039);
        c.line_to(-14.575, -12.642);
        c.line_to(-8.25, -12.546);
        c.line_to(-7.371, -12.546);
        c.line_to(-6.508, -12.546);
        c.curve_to(-5.359, -14.27, -3.958, -15.779, -2.306, -17.072);
        c.curve_to(-0.653, -18.365, 1.214, -19.371, 3.298, -20.089);
        c.curve_to(5.453, -20.808, 7.752, -21.167, 10.195, -21.167);
        c.curve_to(14.217, -21.167, 17.63, -20.233, 20.432, -18.365);
        c.curve_to(23.306, -16.497, 25.317, -14.199, 26.467, -11.469);
        c.curve_to(28.119, -14.127, 30.454, -16.39, 33.471, -18.258);
        c.curve_to(36.56, -20.197, 40.368, -21.167, 44.894, -21.167);
        c.curve_to(51.288, -21.167, 56.065, -19.227, 59.226, -15.348);
        c.curve_to(62.459, -11.469, 64.075, -6.296, 64.075, 0.17);
        c.line_to(64.075, 35.515);
        c.line_to(50.066, 35.515);
        c.line_to(50.066, 2.756);
        c.curve_to(50.066, -0.764, 49.24, -3.422, 47.588, -5.218);
        c.curve_to(45.935, -7.086, 43.708, -8.02, 40.906, -8.02);
        c.curve_to(38.464, -8.02, 36.309, -7.338, 34.441, -5.973);
        c.curve_to(32.645, -4.68, 31.244, -2.848, 30.238, -0.477);
        c.curve_to(29.304, 1.894, 28.837, 4.66, 28.837, 7.82);
        c.line_to(28.837, 35.515);
        c.line_to(14.721, 35.515);
        c.line_to(14.721, 2.756);
        c.curve_to(14.721, -0.764, 13.858, -3.422, 12.134, -5.218);
        c.curve_to(10.482, -7.086, 8.111, -8.02, 5.022, -8.02);
        c.curve_to(2.723, -8.02, 0.676, -7.338, -1.12, -5.973);
        c.curve_to(-2.845, -4.68, -4.173, -2.848, -5.107, -0.477);
        c.curve_to(-6.041, 1.894, -6.508, 4.66, -6.508, 7.82);
        c.line_to(-6.508, 35.515);
        c.line_to(-20.625, 35.515);
        c.close_path();
        let _ = c.fill();
        let _ = c.restore();
        orbit(view, c, span, Some(true));
    });
    let m = state.clone();
    let last = Cell::new(0i64);
    a.add_tick_callback(move |v, clock| {
        let now = clock.frame_time();
        let dt = (now / 1000 - last.replace(now) / 1000).clamp(0, 60) as u32;
        if !v.settings().is_gtk_enable_animations() || !v.is_sensitive() {
            return glib::ControlFlow::Continue;
        }
        let mut redraw = false;
        if !m.paused.get() {
            let old = m.at.get();
            let t = (old + dt) % cycle;
            m.at.set(t);
            redraw = t % step >= step - turn || old / step != t / step;
        }
        let z = m.zoom.get();
        let next = if m.pressed.get() {
            (z - 0.08 * dt as f64 / 95.).max(0.92)
        } else {
            (z + 0.08 * dt as f64 / 170.).min(1.)
        };
        if next != z {
            m.zoom.set(next);
            redraw = true
        }
        if redraw {
            v.queue_draw()
        }
        glib::ControlFlow::Continue
    });
    let m = state.clone();
    let toggle = Rc::new(move |v: &gtk::DrawingArea| {
        if !v.settings().is_gtk_enable_animations() {
            return;
        }
        let paused = !m.paused.get();
        m.paused.set(paused);
        label_for(v, paused);
        if let Some(path) = &file {
            let value = if paused {
                m.at.get().to_string()
            } else {
                String::new()
            };
            let _ = std::fs::write(path, value);
        }
    });
    let gesture = gtk::GestureClick::new();
    let m = state.clone();
    let click = toggle.clone();
    gesture.connect_pressed(move |g, _, x, y| {
        let v = g.widget().unwrap().downcast::<gtk::DrawingArea>().unwrap();
        if (x - v.width() as f64 / 2.).hypot(y - v.height() as f64 / 2.)
            <= v.width().min(v.height()).min(440) as f64 * 0.39
        {
            m.pressed.set(true);
            click(&v)
        }
    });
    let m = state.clone();
    gesture.connect_released(move |_, _, _, _| m.pressed.set(false));
    gesture.connect_cancel(move |_, _| state.pressed.set(false));
    a.add_controller(gesture);
    let keys = gtk::EventControllerKey::new();
    keys.connect_key_pressed(move |k, key, _, _| {
        if matches!(key, gdk::Key::space | gdk::Key::Return) {
            toggle(&k.widget().unwrap().downcast().unwrap());
            return glib::Propagation::Stop;
        }
        glib::Propagation::Proceed
    });
    a.add_controller(keys);
    a
}
#[test]
fn shared_motion() {
    let start = 5 + (word(0) * word(1)) as usize;
    assert!(number(start).abs() < 1e-6);
    assert_eq!(number(start + word(3) as usize), 1.);
    assert_eq!(DATA.len(), 4 * (start + word(3) as usize + 1));
}

pub(super) fn ornament() -> gtk::DrawingArea {
    let art = gtk::DrawingArea::new();
    art.set_draw_func(|view, c, w, h| {
        c.translate(w as f64 / 2., h as f64 / 2.);
        orbit(view, c, (w as f64 * 0.83).min(h as f64 * 1.25), None);
    });
    art
}
fn orbit(view: &gtk::DrawingArea, c: &gtk::cairo::Context, span: f64, foreground: Option<bool>) {
    let color = |role: &str| {
        #[allow(deprecated)]
        let rgb = view.style_context().lookup_color(role).unwrap();
        c.set_source_rgb(rgb.red() as f64, rgb.green() as f64, rgb.blue() as f64)
    };
    let _ = c.save();
    c.scale(span / 330., span / 330.);
    let _ = c.save();
    c.rotate(-29f64.to_radians());
    #[allow(deprecated)]
    let rgb = view.style_context().lookup_color("hrprimary").unwrap();
    for (rx, ry, alpha) in [(186., 84., 0.30), (204., 101., 0.16)] {
        c.set_source_rgba(
            rgb.red() as f64,
            rgb.green() as f64,
            rgb.blue() as f64,
            if foreground == Some(true) {
                alpha * 2.2
            } else {
                alpha
            },
        );
        let _ = c.save();
        c.scale(rx, if foreground.is_some() { ry * 0.70 } else { ry });
        let (start, end) = match foreground {
            Some(true) => (0., TAU / 2.),
            Some(false) => (TAU / 2., TAU),
            None => (0., TAU),
        };
        c.arc(0., 0., 1., start, end);
        let _ = c.restore();
        c.set_line_width(1.35);
        let _ = c.stroke();
    }
    let _ = c.restore();
    if foreground == Some(false) {
        let _ = c.restore();
        return;
    }
    for (x, y, r) in [
        (-117., -90., 18.),
        (-94., -112., 7.),
        (116., 88., 24.),
        (139., 61., 8.),
    ] {
        let _ = c.save();
        c.translate(x, y);
        c.scale(r, r);
        color(if r > 10. { "hrtertiary" } else { "hrprimary" });
        c.move_to(0., -1.);
        for _ in 0..4 {
            c.curve_to(0.12, -0.3, 0.3, -0.12, 1., 0.);
            c.rotate(TAU / 4.)
        }
        let _ = c.fill();
        let _ = c.restore();
    }
    color("hrprimary");
    for x in [-1., 1.] {
        c.arc(
            x * 85.,
            -x * (if foreground.is_some() { 93. } else { 118. }),
            5.,
            0.,
            TAU,
        );
        let _ = c.fill();
    }
    let _ = c.restore();
}
