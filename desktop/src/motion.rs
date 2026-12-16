use crate::Result;
use std::sync::mpsc::{self, RecvTimeoutError, SyncSender};
use std::thread;
use std::time::{Duration, Instant};

const STEP: Duration = Duration::from_millis(4);

#[derive(Default)]
struct Travel {
    x: i32,
    y: i32,
    remaining: i32,
}
impl Travel {
    fn add(&mut self, dx: i32, dy: i32) {
        self.x += dx;
        self.y += dy;
        self.remaining = match self.x.abs().max(self.y.abs()) {
            0 => 0,
            1..=3 => 1,
            4..=12 => 2,
            _ => 3,
        };
    }
    fn next(&mut self) -> (i32, i32) {
        let round = |n: i32| (n + n.signum() * (self.remaining / 2)) / self.remaining;
        let dx = round(self.x);
        let dy = round(self.y);
        self.x -= dx;
        self.y -= dy;
        self.remaining -= 1;
        (dx, dy)
    }
}

enum Event {
    Motion(i32, i32),
    Command(String),
    Stop,
}
type Reply = std::result::Result<(), String>;
pub struct Output {
    tx: SyncSender<Event>,
    reply: mpsc::Receiver<Reply>,
    worker: Option<thread::JoinHandle<()>>,
}
impl Output {
    pub fn new(dry: bool) -> Result<Self> {
        let (tx, rx) = mpsc::sync_channel(64);
        let (response, reply) = mpsc::channel();
        let worker = thread::spawn(move || {
            let result = (|| -> Result<()> {
                let mut device = if dry {
                    None
                } else {
                    Some(crate::input(false)?)
                };
                response.send(Ok(()))?;
                pump(
                    rx,
                    |line| {
                        if let Some(send) = device.as_mut() {
                            send(line)?
                        } else {
                            println!("test: {line:?}")
                        }
                        Ok(())
                    },
                    || {
                        response.send(Ok(()))?;
                        Ok(())
                    },
                )
            })();
            if let Err(e) = result {
                let _ = response.send(Err(e.to_string()));
            }
        });
        reply.recv()??;
        Ok(Self {
            tx,
            reply,
            worker: Some(worker),
        })
    }
    pub fn send(&self, line: &str) -> Result<()> {
        if let Some(m) = line.strip_prefix("M ") {
            let (x, y) = m.split_once(' ').ok_or("motion")?;
            self.tx.send(Event::Motion(
                x.parse::<i32>()?.clamp(-1000, 1000),
                y.parse::<i32>()?.clamp(-1000, 1000),
            ))?;
        } else {
            self.tx.send(Event::Command(line.into()))?;
            self.reply.recv()??;
        }
        Ok(())
    }
}
impl Drop for Output {
    fn drop(&mut self) {
        let _ = self.tx.send(Event::Stop);
        if let Some(handle) = self.worker.take() {
            let _ = handle.join();
        }
    }
}

// One immediate step, then at most two short timer ticks. No predicted movement.
// New samples share the deadline. Buttons and keys always see the final position.
fn pump(
    rx: mpsc::Receiver<Event>,
    mut send: impl FnMut(&str) -> Result<()>,
    ack: impl Fn() -> Result<()>,
) -> Result<()> {
    let mut travel = Travel::default();
    let mut deadline = Instant::now();
    loop {
        let event = if travel.remaining == 0 {
            rx.recv().unwrap_or(Event::Stop)
        } else {
            let wait = deadline.saturating_duration_since(Instant::now());
            match if wait.is_zero() {
                Err(RecvTimeoutError::Timeout)
            } else {
                rx.recv_timeout(wait)
            } {
                Ok(v) => v,
                Err(RecvTimeoutError::Disconnected) => Event::Stop,
                Err(RecvTimeoutError::Timeout) => {
                    let (x, y) = travel.next();
                    send(&format!("M {x} {y}"))?;
                    deadline = Instant::now() + STEP;
                    continue;
                }
            }
        };
        match event {
            Event::Motion(dx, dy) => {
                let idle = travel.remaining == 0;
                travel.add(dx, dy);
                if idle {
                    deadline = Instant::now();
                }
            }
            other => {
                if travel.remaining > 0 {
                    send(&format!("M {} {}", travel.x, travel.y))?;
                    travel = Travel::default();
                }
                if let Event::Command(cmd) = other {
                    send(&cmd)?;
                    ack()?
                } else {
                    return Ok(());
                }
            }
        }
    }
}

#[test]
fn exact_motion() {
    for x in -120..=120 {
        for y in -120..=120 {
            let mut t = Travel::default();
            t.add(x, y);
            let (mut a, mut b) = (0, 0);
            while t.remaining > 0 {
                let (dx, dy) = t.next();
                a += dx;
                b += dy;
            }
            assert_eq!((a, b), (x, y));
        }
    }
}
#[test]
fn click_order() -> Result<()> {
    let (tx, rx) = mpsc::channel();
    for e in [
        Event::Motion(30, -9),
        Event::Motion(-5, 1),
        Event::Command("L".into()),
        Event::Motion(-1, 1),
        Event::Stop,
    ] {
        tx.send(e)?;
    }
    let mut position = (0, 0);
    let mut clicked = None;
    pump(
        rx,
        |s| {
            if s == "L" {
                clicked = Some(position)
            } else {
                let (x, y) = s[2..].split_once(' ').unwrap();
                position.0 += x.parse::<i32>()?;
                position.1 += y.parse::<i32>()?;
            }
            Ok(())
        },
        || Ok(()),
    )?;
    assert_eq!(clicked, Some((25, -8)));
    assert_eq!(position, (24, -7));
    Ok(())
}
