//! How a record's release date from the catalogue is written, apart from the
//! network so it can be tested on its own:
//! `rustc --edition 2021 --test native/src/release_rules.rs`.
//!
//! L8 (from Square 0975aabb, Lelonio). librespot fills what the metadata leaves
//! out with ones (`librespot-core/src/date.rs`): a record dated by its year
//! alone arrives as 1 January, one dated by its month as the 1st of that month.
//! The catalogue cannot say which "1" were real, so a 1 is read as "not known":
//!
//! * 1 January → the year alone, `"1985"`;
//! * the 1st of any other month → the month, `"1985-03"`;
//! * any other day → the whole date, `"1985-03-08"`.
//!
//! The few records that really came out on a 1st lose their day, which is
//! better than printing a day the others did not come out on.

/// `""` when there is no year at all.
pub fn release_label(year: i32, month: u8, day: u8) -> String {
    if year <= 0 {
        return String::new();
    }
    match (month, day) {
        (1, 1) => format!("{year:04}"),
        (_, 1) => format!("{year:04}-{month:02}"),
        _ => format!("{year:04}-{month:02}-{day:02}"),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_year_alone() {
        assert_eq!(release_label(1985, 1, 1), "1985");
    }

    #[test]
    fn the_first_of_a_month_is_the_month() {
        assert_eq!(release_label(1985, 3, 1), "1985-03");
    }

    #[test]
    fn any_other_day_is_the_day() {
        assert_eq!(release_label(1985, 3, 8), "1985-03-08");
        assert_eq!(release_label(2019, 1, 2), "2019-01-02");
    }

    #[test]
    fn no_year_is_nothing() {
        assert_eq!(release_label(0, 1, 1), "");
    }
}
