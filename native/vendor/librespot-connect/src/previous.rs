// Fluidify has already chosen the previous *item* locally. A Connect controller
// sends a generic SkipPrev, whose meaning still depends on elapsed time.
pub(crate) enum Previous {
    Item,
    Connect,
}

impl Previous {
    pub(crate) fn changes_item(self, position_ms: u32) -> bool {
        matches!(self, Self::Item) || position_ms < 3000
    }
}

#[cfg(test)]
mod tests {
    use super::Previous;

    #[test]
    fn previous_item_moves_even_after_twenty_six_seconds() {
        for ms in [0, 2999, 3000, 26_000] {
            assert!(Previous::Item.changes_item(ms));
        }
    }

    #[test]
    fn connect_previous_keeps_the_three_second_rule() {
        assert!(Previous::Connect.changes_item(2999));
        assert!(!Previous::Connect.changes_item(3000));
        assert!(!Previous::Connect.changes_item(26_000));
    }
}
