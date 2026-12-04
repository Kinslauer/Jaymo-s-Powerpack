# Who You Are sheet names Hunters and Artificers
- **Character sheet**: the "Who You Are" parchment showed the raw key (`aim.jaymoskingdoms.sheet.class.hunter`) for a Hunter, and would have for an Artificer, since neither class had a sheet line. Both read "a Hunter" / "an Artificer" now.
- Every class and heritage on the sheet now falls back to its own name ("a Name", "Name heritage") if a future one is added without a line, so no raw key can show again (`AimPageClient.who`).
- Checked: all 22 heritages already had names. Built; not played.
