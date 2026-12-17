use crate::{
    core::dealer::protocol::SkipTo, protocol::context_player_options::ContextPlayerOptionOverrides,
};

use std::ops::Deref;

/// LOCAL PATCH: what the player is already playing, for the device to take as
/// its own.
///
/// The owner of the player can load a track into it directly — it does so when
/// there is no Connect device yet, or the one there was has died — and when a
/// device is up again the music is already going. Loading it again through the
/// device would restart it; this describes it instead: the same shape as a
/// load, minus the load. See [`Spirc::adopt`](crate::Spirc::adopt).
#[derive(Debug, Clone)]
pub struct AdoptRequest {
    /// Handover in which the snapshot was taken.
    pub generation: u64,
    /// Recheck ownership and hold it through activation, never across network I/O.
    pub admit: fn(u64) -> Option<std::sync::MutexGuard<'static, u64>>,
    /// Restore the options with this adoption, so revoked commands leave no follow-ups.
    pub shuffle: bool,
    /// Repeat this track.
    pub repeat_track: bool,
    /// Repeat the whole context.
    pub repeat_context: bool,
    /// The playlist or album the tracks came from, when there is one.
    pub context_uri: Option<String>,
    /// The whole queue, in playing order.
    pub tracks: Vec<String>,
    /// Where the current track sits in `tracks`.
    pub index: usize,
    /// The player's own id for the load in progress, so its events count.
    pub play_request_id: u64,
    /// Where the track is, right now.
    pub position_ms: u32,
    /// How long it is; zero when unknown.
    pub duration_ms: u32,
    /// Whether it is making sound.
    pub playing: bool,
}

impl AdoptRequest {
    /// Apply a queued adoption at the point where it would activate the device.
    pub fn execute<R>(self, activate: impl FnOnce(Self) -> R) -> Option<R> {
        let _ownership = (self.admit)(self.generation)?;
        Some(activate(self))
    }
}

/// LOCAL PATCH: told whenever the account answers a state update with its
/// picture of every device; see [`Spirc::set_cluster_listener`](crate::Spirc::set_cluster_listener).
pub type ClusterListener = std::sync::Arc<dyn Fn(crate::protocol::connect::Cluster) + Send + Sync>;

/// Request for loading playback
#[derive(Debug, Clone)]
pub struct LoadRequest {
    pub(super) context: PlayContext,
    pub(super) options: LoadRequestOptions,
}

impl Deref for LoadRequest {
    type Target = LoadRequestOptions;

    fn deref(&self) -> &Self::Target {
        &self.options
    }
}

#[derive(Debug, Clone)]
pub(super) enum PlayContext {
    Uri(String),
    Tracks(Vec<String>),
    /// LOCAL PATCH: an explicit list of tracks, published under a real context.
    ///
    /// Upstream has the two apart: a context uri, where the order is Spotify's,
    /// or a list of tracks, which is published as `spotify:web-api` because
    /// there is nothing better to call it. Neither fits a queue that *is* a
    /// playlist but not in the playlist's order, which is what shuffling one or
    /// adding a track to it produces, and that is most queues.
    ///
    /// The consequence of calling such a queue `spotify:web-api` is not
    /// cosmetic: no other device can resolve that context, so handing playback
    /// to one gives it a queue that does not play, and handing it back arrives
    /// with a state whose current track cannot be found.
    TracksIn {
        context_uri: String,
        tracks: Vec<String>,
    },
}

/// The parameters for creating a load request
#[derive(Debug, Default, Clone)]
pub struct LoadRequestOptions {
    /// LOCAL PATCH (Fluidify): never populated by remote/untagged commands.
    pub restore_nonce: Option<String>,
    /// Account flags to restore after a local load, under its playback grant.
    /// The caller already supplied the order, unlike a remote shuffle request.
    pub local_options: Option<Options>,
    /// Whether the given tracks should immediately start playing, or just be initially loaded.
    pub start_playing: bool,
    /// Start the playback at a specific point of the track.
    ///
    /// The provided value is used as milliseconds. Providing a value greater
    /// than the track duration will start the track at the beginning.
    pub seek_to: u32,
    /// Options that decide how the context starts playing
    pub context_options: Option<LoadContextOptions>,
    /// Decides the starting position in the given context.
    ///
    /// If the provided item doesn't exist or is out of range,
    /// the playback starts at the beginning of the context.
    ///
    /// If `None` is provided and `shuffle` is `true`, a random track is played, otherwise the first
    pub playing_track: Option<PlayingTrack>,
}

/// The options which decide how the playback is started
///
/// Separated into an `enum` to exclude the other variants from being used
/// simultaneously, as they are not compatible.
#[derive(Debug, Clone)]
pub enum LoadContextOptions {
    /// Starts the context with options
    Options(Options),
    /// Starts the playback as the autoplay variant of the context
    ///
    /// This is the same as finishing a context and
    /// automatically continuing playback of similar tracks
    Autoplay,
}

/// The available options that indicate how to start the context
#[derive(Debug, Default, Clone)]
pub struct Options {
    /// Start the context in shuffle mode
    pub shuffle: bool,
    /// Start the context in repeat mode
    pub repeat: bool,
    /// Start the context, repeating the first track until skipped or manually disabled
    pub repeat_track: bool,
}

impl From<ContextPlayerOptionOverrides> for Options {
    fn from(value: ContextPlayerOptionOverrides) -> Self {
        Self {
            shuffle: value.shuffling_context.unwrap_or_default(),
            repeat: value.repeating_context.unwrap_or_default(),
            repeat_track: value.repeating_track.unwrap_or_default(),
        }
    }
}

impl LoadRequest {
    /// Create a load request from a `context_uri`
    ///
    /// For supported `context_uri` see [`SpClient::get_context`](librespot_core::spclient::SpClient::get_context)
    ///
    /// Equivalent to using [`/me/player/play`](https://developer.spotify.com/documentation/web-api/reference/start-a-users-playback)
    /// and providing `context_uri`
    pub fn from_context_uri(context_uri: String, options: LoadRequestOptions) -> Self {
        Self {
            context: PlayContext::Uri(context_uri),
            options,
        }
    }

    /// LOCAL PATCH: create a load request from a set of `tracks` that belong to
    /// a real context, keeping the caller's order and publishing the context.
    pub fn from_tracks_in(
        context_uri: String,
        tracks: Vec<String>,
        options: LoadRequestOptions,
    ) -> Self {
        Self {
            context: PlayContext::TracksIn {
                context_uri,
                tracks,
            },
            options,
        }
    }

    /// Create a load request from a set of `tracks`
    ///
    /// Equivalent to using [`/me/player/play`](https://developer.spotify.com/documentation/web-api/reference/start-a-users-playback)
    /// and providing `uris`
    pub fn from_tracks(tracks: Vec<String>, options: LoadRequestOptions) -> Self {
        Self {
            context: PlayContext::Tracks(tracks),
            options,
        }
    }
}

/// An item that represent a track to play
#[derive(Debug, Clone)]
pub enum PlayingTrack {
    /// Represent the track at a given index.
    Index(u32),
    /// Represent the uri of a track.
    Uri(String),
    #[doc(hidden)]
    /// Represent an internal identifier from spotify.
    ///
    /// The internal identifier is not the id contained in the uri. And rather
    /// an unrelated id probably unique in spotify's internal database. But that's
    /// just speculation.
    ///
    /// This identifier is not available by any public api. It's used for varies in
    /// any spotify client, like sorting, displaying which track is currently played
    /// and skipping to a track. Mobile uses it pretty intensively but also web and
    /// desktop seem to make use of it.
    Uid(String),
}

impl TryFrom<SkipTo> for PlayingTrack {
    type Error = ();

    fn try_from(value: SkipTo) -> Result<Self, Self::Error> {
        // order of checks is important, as the index can be 0, but still has an uid or uri provided,
        // so we only use the index as last resort
        if let Some(uri) = value.track_uri {
            Ok(PlayingTrack::Uri(uri))
        } else if let Some(uid) = value.track_uid {
            Ok(PlayingTrack::Uid(uid))
        } else if let Some(index) = value.track_index {
            Ok(PlayingTrack::Index(index))
        } else {
            Err(())
        }
    }
}

#[derive(Debug)]
pub(super) enum SpircPlayStatus {
    Stopped,
    LoadingPlay {
        position_ms: u32,
    },
    LoadingPause {
        position_ms: u32,
    },
    Playing {
        nominal_start_time: i64,
        preloading_of_next_track_triggered: bool,
    },
    Paused {
        position_ms: u32,
        preloading_of_next_track_triggered: bool,
    },
}
