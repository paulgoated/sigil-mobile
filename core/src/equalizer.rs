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

#[derive(Debug, Clone, Copy, Default)]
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
    /// The bands that change something, in front, and how many there are.
    bands: [(usize, Band); 10],
    active: usize,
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
            bands: Default::default(),
            active: 0,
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
        self.active = 0;
        for (i, &f0) in BANDS.iter().enumerate() {
            if let Some(band) = peaking(f0.into(), settings.gains[i].into(), self.sample_rate) {
                self.bands[self.active] = (i, band);
                self.active += 1;
            }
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
        // Without bands there is too little to do for this to be quicker.
        if let (Ok(state), true) = (<&mut [_; 2]>::try_from(&mut self.state[..]), enabled) {
            // Almost all music. Both sides at once, which processors can do in one step.
            let bands = &self.bands[..self.active];
            let mut z = [[[0.0; 2]; 2]; 10];
            for (z, (i, _)) in z.iter_mut().zip(bands) {
                *z = [[state[0][*i][0], state[1][*i][0]], [state[0][*i][1], state[1][*i][1]]];
            }
            let preamp = self.preamp;
            // Kept out of memory until the end.
            let (mut envelope, mut gain) = (self.envelope, self.level_gain);
            for frame in samples.chunks_exact_mut(2) {
                let mut x = [f64::from(frame[0]) / 32768.0 * preamp, f64::from(frame[1]) / 32768.0 * preamp];
                for (z, (_, c)) in z.iter_mut().zip(bands) {
                    let y = [c.b0 * x[0] + z[0][0], c.b0 * x[1] + z[0][1]];
                    z[0] = [c.b1 * x[0] - c.a1 * y[0] + z[1][0], c.b1 * x[1] - c.a1 * y[1] + z[1][1]];
                    z[1] = [c.b2 * x[0] - c.a2 * y[0], c.b2 * x[1] - c.a2 * y[1]];
                    x = y;
                }
                if normalize {
                    x = [x[0] * gain, x[1] * gain];
                }
                let x = x.map(soft_clip);
                frame[0] = to_sample(x[0]);
                frame[1] = to_sample(x[1]);
                if normalize {
                    level(&mut envelope, &mut gain, x[0].abs().max(x[1].abs()), attack, release);
                }
            }
            (self.envelope, self.level_gain) = (envelope, gain);
            for (z, (i, _)) in z.iter().zip(bands) {
                for side in 0..2 {
                    state[side][*i] = [z[0][side], z[1][side]];
                }
            }
            return;
        }
        for frame in samples.chunks_exact_mut(self.state.len()) {
            let mut peak = 0f64;
            for (sample, state) in frame.iter_mut().zip(&mut self.state) {
                let mut x = f64::from(*sample) / 32768.0;
                if enabled {
                    x *= self.preamp;
                    for (i, c) in &self.bands[..self.active] {
                        let z = &mut state[*i];
                        let y = c.b0 * x + z[0];
                        z[0] = c.b1 * x - c.a1 * y + z[1];
                        z[1] = c.b2 * x - c.a2 * y;
                        x = y;
                    }
                }
                if normalize {
                    x *= self.level_gain;
                }
                x = soft_clip(x);
                *sample = to_sample(x);
                peak = peak.max(x.abs());
            }
            if normalize {
                level(&mut self.envelope, &mut self.level_gain, peak, attack, release);
            }
        }
    }
}

/// Instead of harsh digital clipping.
#[inline(always)]
fn soft_clip(x: f64) -> f64 {
    if x.abs() > 0.9 { x.signum() * (0.9 + 0.1 * ((x.abs() - 0.9) / 0.1).tanh()) } else { x }
}

#[inline(always)]
fn to_sample(x: f64) -> i16 {
    (x.clamp(-1.0, 1.0) * 32767.0) as i16
}

/// Follows how loud it is, and slowly turns it up or down.
#[inline(always)]
fn level(envelope: &mut f64, gain: &mut f64, peak: f64, attack: f64, release: f64) {
    let coeff = if peak > *envelope { attack } else { release };
    *envelope = coeff * *envelope + (1.0 - coeff) * peak;
    let wanted = (0.16 / envelope.max(1e-4)).clamp(0.35, 2.8);
    *gain += (wanted - *gain) * 0.00002;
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
