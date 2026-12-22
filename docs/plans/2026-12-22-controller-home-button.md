# Controller Home button (queued, 2026-12-22)

The request: "How do I make the home button on my controller send me home when in an emulator ... But for an external controller". The user chose to build it into Wii-S ("2 please. Add it to the list of things to build").

## The idea

- An Android accessibility service in Wii-S.
- It catches the Home/Guide button (`KEYCODE_BUTTON_MODE`) on any controller, built-in or external (Bluetooth or USB), while a game or another app is in front.
- It then takes the user to Wii-S Home.

## Promised to the user

- Wii-S reacts only to that one button.
- Nothing is logged or sent anywhere.
- The user switches the service on once, in Android Settings > Accessibility.
- A press or a hold, so a quick tap can still reach an emulator's own menu.

## Status

Not started. It runs through the full five-agent loop after the 0.8.3 release. The decoder raises the design questions:

- press or hold, and the hold time;
- the Settings row and its wording;
- the setup flow;
- how to behave when the service is off.
