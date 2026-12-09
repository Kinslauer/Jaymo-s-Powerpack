# nanite body, part 3c - Tock at the Tinkerer's bench

With Tock in you, Tock now speaks up at the bench. Building a gadget gets "Holding the parts. Go on." and studying a watched ability gets "Your notes are slower than your hands. I'll keep up." Each line comes a moment after the bench's own message, and at most once every ten minutes. Kingdoms reaches Tock through `PowersCompat.tockRemark`, which calls Powers' `NaniteBody.tockRemark`.

Built. Not played.
