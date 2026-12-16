# ] goes straight to a prompted wheel option (Takedowns)
- **Prompted ]**: while the "]: Takedowns" hint is up (the Takedowns window's own key unbound), any press of ], tap or hold, opens the Takedowns window straight away, and a second press closes it. No wheel, no last pick (it used to sit you down or open the wheel on your last slice), and a power move picked on the Powers ring gives way too; it's back on ] once nobody is in reach.
- The window opened this way doesn't change the wheel: your last pick (Sit, say) is still what a tap repeats afterwards, and the wheel still opens on the slice you used last.
- New `client/WheelPrompts`: any later prompt that names ] for a wheel option registers there; `MeditateClient.press` asks it first. `finisher/TakedownsClient` registers the Takedowns window.
- Built and compiled; not played.
