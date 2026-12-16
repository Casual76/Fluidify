use crate::{
    core::{Error, dealer::protocol::SetQueueCommand},
    state::{ConnectState, context::ContextType, metadata::Metadata, provider::IsProvider},
};

// LOCAL PATCH: `handle_shuffle` is gone from here.
//
// It was the half of shuffling that reorders the context, and this device does
// not do that half any more: the app owns the running order and hands it over
// with `Spirc::set_queue_tracks`, so a device that shuffled as well made two
// orders for one queue. What is left of shuffle is the flag, which
// `SpircTask::handle_shuffle` writes straight into the published state.
//
// Deleted rather than left unused so the next person reading this file is not
// told there are two ways to shuffle. `shuffle_new` and `shuffle_restore` in
// `options.rs` are untouched: a transfer still arrives with the account's own
// permutation, and that one is not this device's to redraw.
impl ConnectState {
    pub fn handle_set_queue(&mut self, set_queue: SetQueueCommand) {
        self.set_next_tracks(set_queue.next_tracks);
        self.set_prev_tracks(set_queue.prev_tracks);
        self.update_queue_revision();
    }

    pub fn handle_set_repeat_context(&mut self, repeat: bool) -> Result<(), Error> {
        self.set_repeat_context(repeat);

        if repeat {
            if let ContextType::Autoplay = self.fill_up_context {
                self.fill_up_context = ContextType::Default;
            }
        }

        let current_track = self.current_context_index()?;
        self.reset_playback_to_position(Some(current_track))
    }

    /// LOCAL PATCH: which occurrence in the context is playing. Looked up by
    /// uri, the second A of A-A-B was the first one, and A followed it again.
    fn current_context_index(&self) -> Result<usize, Error> {
        let ctx = self.get_context(ContextType::Default)?;
        let known = self.current_track(|current| {
            let index = current.get_context_index()
                .or_else(|| self.player().index.as_ref().map(|index| index.track as usize))?;
            let row = ctx.tracks.get(index)?;
            (!current.is_queue() && row.uri == current.uri).then_some(index)
        });
        match known {
            Some(index) => Ok(index),
            None => Ok(ConnectState::find_index_in_context(ctx, |t| self.current_track(|t| &t.uri) == &t.uri)?),
        }
    }
}
