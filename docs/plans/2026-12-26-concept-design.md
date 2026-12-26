# The owner's concept design (2026-12-26)

The owner sent five concept pictures "on how to take Wii-s to the next level". The third shows six Home layouts.
Copies are kept outside git in `dist/concepts/`. They contain other companies' characters and covers:
Wii-S uses original art, and only the player's own box art and game art.

## The owner's answers
- **Wanted:** the glossy look (raised soft cards, coloured icon tiles, the Wii-s wordmark), scenes behind Home,
  and a richer bottom screen. "New pages" (the My Thor page, icon grids, carousel) was not picked.
- **Layouts:** all four kinds: big game banner, big clock, game shelf, dots and shapes. They are the themes,
  in place of Cream, Arcade and "Your art".
- **Background, three choices:** "game art from steamdb, the users own background, or the standard dotted background."
  The owner has a new concept for the dotted background and has still to send it.
- **Online information:** game details (genre, players, description) and weather.
  Details come from both a free list matched on the Thor (libretro database, no account) and, optionally,
  ScreenScraper with the owner's own free account. Weather uses a typed city, not location.
- **Round 4 is dropped** (2026-12-26). From it, the new bottom screen takes: tap to play from console and collection
  pages, the emulator Play will really use, and saying when none is installed.
- **Order:** after Continue playing and round 3 ship: the look, then backgrounds, then layouts,
  then the bottom screen and online information. The experience fixes come after the new design.

## Not possible or not yet real
- Managing emulator save states: Wii-S cannot reach them.
- Ratings such as "92%": no source.
- Painted scenes like the concepts': Wii-S cannot draw them; they come from game art or the owner's own pictures.

## Privacy rules for the online parts
- Each is off until the owner turns it on, and says what is sent and to whom.
- Account details and keys go only to their own sites, live in `wiis_secrets`, and are never backed up or logged.

## The dotted background (sent 2026-12-26)
The owner's new "standard" background (`dist/concepts/dotted-background.jpg`): a pale periwinkle field, pink-lavender
glow at the left, and four soft halftone dot clusters in the corners (blue top left and bottom right, white top right
and bottom left), dots shrinking to nothing toward the middle. To be drawn in code. A first mock is in
`design/concepts/dotted-background.js`. The owner approved the dark version they were shown ("Yes, use the dark version", 2026-12-26).
That mock is the reference for both modes: `design/concepts/dotted-background.js`.

## Game details page (asked 2026-12-26: "can you add a game details page")
- A full page on the **top screen**, driven by the controller; the bottom screen shows the actions.
- **A plays, Y opens it.** Today's Y (emulator choice) moves onto the page and stays in the Select menu.
- Shows: about the game (art, description, genre, players, release year), your play (time, last played,
  achievements), actions (Continue or Play, Start over, Pin, Collections, Emulator) and pictures to flip through
  (SteamGridDB art; screenshots only come from ScreenScraper).
- Built with the bottom screen and online information step, which it depends on for details and screenshots.
