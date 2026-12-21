#![warn(missing_docs)]
#![doc=include_str!("../README.md")]

#[macro_use]
extern crate log;

use librespot_core as core;
use librespot_playback as playback;
use librespot_protocol as protocol;

mod context_resolver;
mod model;
mod not_loaded;
mod shuffle_vec;
mod previous;
mod spirc;
mod state;

/// LOCAL PATCH (Fluidify, from Square 498ad164): while the account's playback
/// is being handed to another player on this phone (Spotify's Soloist), the
/// song librespot is playing goes on: it does not move to the next one at its
/// end, and the device going inactive does not stop it. The app clears it once
/// the other player is heard.
pub static KEEP_SOUNDING: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);

/// LOCAL PATCH (Fluidify, from Square d9e9ae8e): this Connect device is marked
/// hidden, so the account's device lists show the phone once, as the other
/// player on it (Soloist), not twice.
pub static HIDE_DEVICE: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);

/// LOCAL PATCH (Fluidify, R-11): the app moves the phone's own volume for what
/// another device asks of this one, as it does for Soloist, and says here what
/// it is at. Without it (the watch) the volume is the mixer's, as upstream.
pub static APP_OWNS_VOLUME: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);

pub use model::*;
pub use spirc::*;
pub use state::*;
