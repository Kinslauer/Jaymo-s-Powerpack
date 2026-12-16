# "Who are you?" typed on black on a first join and a first rebirth
- **First join** (a new character on a world or server): the screen stays black for a second, then "Who are you?" types out slowly in white at double size, 0.15 s a letter with a 1.5 s pause after "Who". The narrator says it once it's out, it holds 2 s, then glides up and shrinks into the story page's own gold "Who are you?" title while the page fades in. Each player gets it once per world.
- **First rebirth** (Andy's note): the white light fades back down to black, then "You're back?! Who are you now?" types with pauses after "You're back?!" and "Who are you"; it glides up and fades as the page and its title fade in. Once per player per world.
- It types while the world loads behind it; if the start is still loading when the line is done, it fades and the "Your story is being written" tips screen comes up as before.
- A click or key finishes the line at once; a second one goes on.
- Narrator: the first join's line uses the existing "Who are you?" clip. The rebirth line (`story.jaymoskingdoms.intro.reborn`) needs its clip made (`python tools/voices/make_voices.py narrator`); until then the narrator says "Who are you?" there.
- Classes: StoryIntro (server, attachment `jaymoskingdoms:story_intros`, payload `story_intro`), client StoryIntroScreen; LifeStoryScreen (fade-in under the title, no double reading), StoryHoldScreen and StoryCurtain wait for it.
- Compiled; not played.
