# Long talks click through with no "Go on." between lines
Andy (2026-12-08, clip of the pilgrim on The Pilgrim's Road): "You should click through these messages without a 'go on'
every few messages."
- **One talk, every line:** a tale talk of several pages (`Tales.say`) now sends all its pages at once
  (`TalkNet.Ask.more`, `Menus.ask(.., more, ..)`). In the talk box each line types out and is clicked through
  ("Click to continue"), the next coming straight up, and the replies come up after the last. Before, every page was its
  own hail with a "Go on." answer: the talk closed, you right clicked them again, picked "Go on." and said it on camera.
- **Talk steps that run on:** a talk step with nothing to answer whose way on is straight into another talk by the same
  one (81 such steps in the tales) is said together with it, no "Go on." between the two (`Tales.flowsOn`, `CARRIED`).
  The first step is written up, marked and paid as it's said. A last talk with nothing to answer and nowhere to go on to
  still closes with its "Go on.".
- **As a hail:** a talk not yet opened in the box shows its lines over their head in turn, each long enough to read
  (`AskHails`, 2 s + 45 ms a letter), the 30 s wait for an answer counting from the last. With a talk already on with
  them, every line goes in the box (`DialogueCinematic.saidAll`, lines already up not said twice). Without MCA the
  talk box's own line queues them the same way (`TalkScreen.rest`).
- Built; not played.
