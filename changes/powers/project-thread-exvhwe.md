# bare fists stay out of your own head
- **Fist poses**: bare arms held a fist stance with the forearm two to five pixels inside the fighter's own head, worst in the air and when looking down. A bent arm is now drawn swung out and down just far enough to clear it (`BodyRig.fist`, `inHead`). It's only the drawing: where a blow strikes, what a guard stops and what a blow meets are read from the arm as it was (`blowFist`, `blowElbow`), and your own first-person view is unchanged.
- Game test: `HandsTests.bareArmsStayOutOfTheHead`.
