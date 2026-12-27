//! How long the equalizer takes for a second of music: `cargo run --release --example speed`.
//! The last number tells whether two versions sound the same.

use sigil_core::equalizer::{Equalizer, Settings, PRESETS};
use std::hint::black_box;
use std::time::Instant;

const RATE: u32 = 48_000;

fn main() {
    // Ten seconds of noise and tones, from very quiet to too loud.
    let mut seed = 1u32;
    let song: Vec<i16> = (0..RATE as usize * 20)
        .map(|i| {
            seed = seed.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
            let noise = (seed >> 16) as i16 as f64 / 32768.0;
            let tone = (i as f64 * 0.02).sin();
            let loud = i as f64 / (RATE as f64 * 20.0);
            ((noise * 0.3 + tone * 0.7) * loud * 32767.0) as i16
        })
        .collect();
    let all = [6.0, 5.0, 4.0, 2.0, 1.0, -1.0, 2.0, 3.0, 4.0, 5.0];
    let cases = [
        ("all 10 bands + leveling", Settings { enabled: true, gains: all, preamp_db: 2.0, normalize: true }),
        ("all 10 bands", Settings { enabled: true, gains: all, preamp_db: 2.0, normalize: false }),
        ("bass boost, 4 bands", Settings { enabled: true, gains: PRESETS[1].1, preamp_db: 0.0, normalize: false }),
        ("leveling only", Settings { normalize: true, ..Default::default() }),
    ];
    for (name, settings) in cases {
        let mut times = Vec::new();
        let mut sum = 0u64;
        for _ in 0..25 {
            let mut eq = Equalizer::new(RATE, 2);
            eq.set(settings);
            let mut out = song.clone();
            let start = Instant::now();
            // As the player hands it over: about 40 ms at a time.
            for part in out.chunks_mut(4096) {
                eq.process(black_box(part));
            }
            times.push(start.elapsed().as_secs_f64() * 1e6 / 10.0);
            sum = out.iter().fold(14_695_981_039_346_656_037, |h, s| (h ^ u64::from(*s as u16)).wrapping_mul(1_099_511_628_211));
        }
        times.sort_by(f64::total_cmp);
        println!("SPEED eq | {name} | {:.1} | {:.1} | {sum:016x}", times[12], times[23]);
    }
}
