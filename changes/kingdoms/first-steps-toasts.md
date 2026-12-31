# Toasts and the life aim's page wait for your first steps
- **After joining or a new life**, the advancement toasts earned on joining (and new-recipe, heritage and other toasts) no
  longer come up over the opening: they wait until the story, MCA's creator and every opening film (the farmhand's wake,
  a place's entrance, story scenes, a Z Fighter start's opening, the eyes opening on a wake) are over and you press a
  movement key (walk, strafe, jump or sneak). Then they come up in the order they were earned, each for its full time.
  Recipe toasts held meanwhile still gather into one toast.
- **The life aim's page** ("You are <name>, a <class> of <heritage> heritage", the scrap or the book page) waits the same
  way, so it opens as you take your first steps, never over a cinematic.
- **Later on**, a toast that comes while any film, cutscene or talk camera plays waits for it to end (no step needed).
- If no step ever comes (keys held dead by something unknown), everything is let through after two minutes in the clear.
- The heritage toast's chime now sounds as the toast shows, not when it was earned.
- Client only: `client/FirstSteps`, `mixin/tweaks/HeldToastsMixin` (ToastManager addToast/getToast), `AimPageClient`,
  `HeritageToast`. Built; not played.
