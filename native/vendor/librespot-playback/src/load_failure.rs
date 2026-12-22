// SPDX-License-Identifier: MIT
//! Fluidify local extension to librespot: what a load that failed says of the
//! song, and what to do about it (R-16, B-5). Tested in native/src/device_tests.rs.

use std::time::Duration;

use librespot_core::{Error, spclient::SpClientError};
use librespot_metadata::MetadataError;

/// How many times a failed load is tried again before the track is called
/// unavailable, and how long the first wait is (it doubles each time).
///
/// Four attempts over about seven seconds. Long enough to ride out a lift, a
/// tunnel or a handover between cells, short enough that a track which really
/// is gone does not hold the queue for a minute.
const MAX_LOAD_ATTEMPTS: u8 = 3;
const LOAD_RETRY_BACKOFF: Duration = Duration::from_millis(900);

/// Why a track did not load.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum LoadFailure {
    /// No network, no answer, an answer that made no sense.
    Failed,
    /// The app is offline by the listener's choice.
    NetworkDenied,
    /// The key was refused, or did not come. Already asked for several times
    /// with long waits in between (`audio_key.rs`).
    NoKey,
    /// The catalogue answered, and this account cannot play the song.
    Unplayable,
}

/// What the player does next.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Next {
    /// Neither a try that failed nor a song that cannot be had.
    Stop,
    Again(Duration),
    Unavailable { unplayable: bool },
}

/// `attempt`: how many repeats this load has had.
///
/// Only what may go differently is tried again. A refusal of the song will
/// not, and six seconds of silence for each made half a minute of five such
/// songs in a row. A key has had its repeats already: four times three, up to
/// thirty seconds apart, were minutes on a song that will not play.
pub fn after(failure: LoadFailure, attempt: u8) -> Next {
    match failure {
        LoadFailure::NetworkDenied => Next::Stop,
        LoadFailure::Unplayable => Next::Unavailable { unplayable: true },
        LoadFailure::NoKey => Next::Unavailable { unplayable: false },
        LoadFailure::Failed if attempt < MAX_LOAD_ATTEMPTS => {
            Next::Again(LOAD_RETRY_BACKOFF * (1 << attempt))
        }
        LoadFailure::Failed => Next::Unavailable { unplayable: false },
    }
}

/// How long the player waits before it puts back on a song whose stream failed.
pub(crate) const RELOAD_AFTER: Duration = LOAD_RETRY_BACKOFF;

/// Whether the catalogue has said no to this song, as opposed to the many ways
/// of not getting an answer: they are the same `Error`, and even the same kind
/// (`Unavailable`).
///
/// Not an HTTP status: that is about the request, which is the same for every
/// song, and going past each of them empties the queue.
pub fn refused_by_the_catalogue(error: &Error) -> bool {
    matches!(
        error.error.downcast_ref::<MetadataError>(),
        Some(
            MetadataError::ExplicitContentFiltered
                | MetadataError::NonPlayable
                | MetadataError::InvalidDuration(_)
        )
    ) || matches!(error.error.downcast_ref::<SpClientError>(), Some(SpClientError::NotFound))
}

/// What one of the `alternatives` of a song without files of its own answered.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Alternative {
    Playable,
    Refused,
    NoAnswer,
}

/// Whether the song is refused through its alternatives: every one of them is.
/// One that did not answer may still be the one that plays.
pub fn all_refused(alternatives: &[Alternative]) -> bool {
    alternatives.iter().all(|one| *one == Alternative::Refused)
}
