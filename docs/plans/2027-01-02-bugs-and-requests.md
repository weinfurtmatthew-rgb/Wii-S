# The owner's bug reports and requests (2027-01-02, on 0.9.1)

## Bugs, in their words
1. "In the newest update, everything breaks, the bottom screen stops working, the controls stop working, in settings the menus won't work"
2. "When the bottom notification saying new games found, it moves the screen up a little squishing the games. It also removes a row when looking at the console games or apps"
3. "On the Home Screen, the bottom pin row is kinda squished."
4. "When scrolling rows, if the user clicks down to fast it goes directly to the navigation pill at the bottom"
5. "The animation only plays on the top screen"

## Requests, in their words
- "an in game menu"
- "An app switcher or active apps/games"
- "Headphone battery in the info pill on the top right"
- "App renaming"
- "An animation play when opening the app options (move, size, remove menu)"
- "Mock up of docked mode"
- "Also add sound bites to apps when hovering over them" / "The sound bites are per app"

## Added later the same day

- "There's also another bug where when in a game, the bottom screen doesn't respond"

## Cause found for the freeze (both also happen on 0.9.0 and 0.8.8)

1. Leaving a page inside Settings hands the controller to Home, hidden behind Settings.
2. The bottom screen stops updating and turning pages while a game runs on the top screen.

## Shipped in 0.9.2 (plan: 2027-01-02-v0.9.2-fixes.md)

- Settings losing the controller: focus could enter Home or a leaving page behind Settings.
- Bottom screen dead during games: its window stopped with Home.
- Message squishing the page: it was a child of the page's column; now drawn over it.
- Squished pin row: the page was a few dp short; consoles and card give it up.
- Fast Down reaching the dock: the next grid row was not laid out yet; it is now scrolled to first.
- Animation only on the top screen: not built, waiting for the owner to say which one.

