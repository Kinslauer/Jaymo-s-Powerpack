# Cleave for Powers

Adapted from [DH1120 / zinkaive, Cleave](https://github.com/zinkaive/Cleave/tree/c2c819a642949bd5536ba8da5d5010b96f233a6f).
Upstream declares MIT in gradle.properties. See licenses/cleave/LICENSE.

The player shove uses GreatswordGuardBash timing and resistance. AirCombo adapts RisingMotion, AerialMotion and PlungeMotion to the shared weapon engine. Player input, guard stances, weapon selection, hit stop, sound, shake and effects stay in Powers. Heavy enemy steps still use the grab slam. The greatsword, its pickup and its enchantment gates are excluded.

CleaveMotion uses the right-hand trajectories from assets/cleave/animations/greatsword, reduced to nine samples per action. Each axis is centered on the first sample and divided by its largest absolute displacement with a 0.35 minimum divisor. The held weapon and arm renderers layer those curves over the equipped weapon. No NeoForge dependency.
