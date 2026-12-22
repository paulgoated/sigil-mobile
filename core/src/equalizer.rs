//! 10-band peaking equalizer + preamp + gentle loudness leveling on 16-bit PCM.

use std::f64::consts::PI;

pub const BANDS: [f32; 10] = [31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0];
pub const BAND_LABELS: [&str; 10] = ["31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k"];

pub const PRESETS: [(&str, [f32; 10]); 10] = [
    ("Flat", [0.0; 10]),
    ("Bass boost", [6.0, 5.0, 4.0, 2.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0]),
    ("Bass & treble", [5.0, 4.0, 2.0, 0.0, -1.0, -1.0, 0.0, 2.0, 4.0, 5.0]),
    ("Vocal", [-2.0, -2.0, -1.0, 1.0, 3.0, 4.0, 3.0, 1.0, 0.0, -1.0]),
    ("Treble", [0.0, 0.0, 0.0, 0.0, 0.0, 1.0, 2.0, 4.0, 5.0, 6.0]),
    ("Pop", [-1.0, 1.0, 3.0, 4.0, 3.0, 0.0, -1.0, -1.0, 1.0, 2.0]),
    ("Rock", [4.0, 3.0, 2.0, 0.0, -1.0, 0.0, 2.0, 3.0, 4.0, 4.0]),
    ("Electronic", [5.0, 4.0, 1.0, 0.0, -2.0, 1.0, 0.0, 1.0, 4.0, 5.0]),
    ("Acoustic", [3.0, 3.0, 2.0, 1.0, 1.0, 1.0, 2.0, 3.0, 2.0, 1.0]),
    ("Night", [-3.0, -2.0, -1.0, 0.0, 1.0, 1.0, 0.0, -2.0, -3.0, -4.0]),
];

#[derive(Debug, Clone, Copy, PartialEq, Default)]
pub struct Settings {
    pub enabled: bool,
    pub gains: [f32; 10],
    pub preamp_db: f32,
    pub normalize: bool,
}

#[derive(Debug, Clone, Copy)]
struct Band {
    b0: f64,
    b1: f64,
    b2: f64,
    a1: f64,
    a2: f64,
}

pub struct Equalizer {
    sample_rate: f64,
    settings: Settings,
    preamp: f64,
    /// None for bands that change nothing.
    bands: [Option<Band>; 10],
    /// Filter state per channel per band.
    state: Vec<[[f64; 2]; 10]>,
    envelope: f64,
    level_gain: f64,
}

impl Equalizer {
    pub fn new(sample_rate: u32, channels: usize) -> Self {
        assert!(sample_rate > 0 && channels > 0);
        Equalizer {
            sample_rate: sample_rate.into(),
            settings: Settings::default(),
            preamp: 1.0,
            bands: [None; 10],
            state: vec![[[0.0; 2]; 10]; channels],
            envelope: 0.1,
            level_gain: 1.0,
        }
    }

    /// For a stream in another format. The leveling carries on.
    pub fn configure(&mut self, sample_rate: u32, channels: usize) {
        assert!(sample_rate > 0 && channels > 0);
        self.sample_rate = sample_rate.into();
        self.state = vec![[[0.0; 2]; 10]; channels];
        self.set(self.settings);
    }

    /// Can be called while playing: the filters carry on without a click.
    pub fn set(&mut self, settings: Settings) {
        self.settings = settings;
        self.preamp = 10f64.powf(f64::from(settings.preamp_db) / 20.0);
        for (i, band) in self.bands.iter_mut().enumerate() {
            *band = peaking(BANDS[i].into(), settings.gains[i].into(), self.sample_rate);
        }
    }

    /// Forget the past sound, after a seek.
    pub fn flush(&mut self) {
        self.state.fill([[0.0; 2]; 10]);
    }

    /// Changes interleaved samples in place.
    pub fn process(&mut self, samples: &mut [i16]) {
        let Settings { enabled, normalize, .. } = self.settings;
        if !enabled && !normalize {
            return;
        }
        // leveling: slow envelope follower with a limited gain range
        let attack = (-1.0 / (0.4 * self.sample_rate)).exp();
        let release = (-1.0 / (3.0 * self.sample_rate)).exp();
        for frame in samples.chunks_exact_mut(self.state.len()) {
            let mut peak = 0f64;
            for (sample, state) in frame.iter_mut().zip(&mut self.state) {
                let mut x = f64::from(*sample) / 32768.0;
                if enabled {
                    x *= self.preamp;
                    for (band, z) in self.bands.iter().zip(state) {
                        let Some(c) = band else { continue };
                        let y = c.b0 * x + z[0];
                        z[0] = c.b1 * x - c.a1 * y + z[1];
                        z[1] = c.b2 * x - c.a2 * y;
                        x = y;
                    }
                }
                if normalize {
                    x *= self.level_gain;
                }
                // soft clip instead of harsh digital clipping
                if x.abs() > 0.9 {
                    x = x.signum() * (0.9 + 0.1 * ((x.abs() - 0.9) / 0.1).tanh());
                }
                *sample = (x.clamp(-1.0, 1.0) * 32767.0) as i16;
                peak = peak.max(x.abs());
            }
            if normalize {
                let coeff = if peak > self.envelope { attack } else { release };
                self.envelope = coeff * self.envelope + (1.0 - coeff) * peak;
                let wanted = (0.16 / self.envelope.max(1e-4)).clamp(0.35, 2.8);
                self.level_gain += (wanted - self.level_gain) * 0.00002;
            }
        }
    }
}

/// RBJ peaking EQ, Q ≈ 1.1 for octave-spaced bands.
fn peaking(f0: f64, db: f64, sample_rate: f64) -> Option<Band> {
    if db.abs() < 0.05 || f0 >= sample_rate / 2.0 {
        return None;
    }
    let a = 10f64.powf(db / 40.0);
    let w0 = 2.0 * PI * f0 / sample_rate;
    let alpha = w0.sin() / (2.0 * 1.1);
    let a0 = 1.0 + alpha / a;
    let b1 = -2.0 * w0.cos() / a0;
    Some(Band { b0: (1.0 + alpha * a) / a0, b1, b2: (1.0 - alpha * a) / a0, a1: b1, a2: (1.0 - alpha / a) / a0 })
}
