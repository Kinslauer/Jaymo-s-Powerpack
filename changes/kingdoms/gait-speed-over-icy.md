# Horse gaits change the speed again
- **Scrolling between halt, walk, trot, canter and gallop changes how fast your horse goes again.** Since Icy's Better Horses came back, every gait ran at the same speed, halt too (about 10 blocks a second on the Deck, 2026-12-20): Icy's gear speed and ours both answered at the end of the horse's ridden speed, and only Icy's was heard. Ours now wraps the whole of it, so the gait always sets the speed, and a starter horse is held to its cap again.
- Classes: `mixin/equestrian/AbstractHorseMixin` (`getRiddenSpeed`, now a `@WrapMethod`).
- Built; not played.
