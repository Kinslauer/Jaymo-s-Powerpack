# nanites: the Scout swarm shows as cubes (MCA bodies, first person)

- Bug fix (Andy, two clips): turning into the Scout swarm left nothing on screen. A player MCA draws as one of its
  villagers has no vanilla body (MCA gives the renderer no render type for it), so the cube cloud had nothing to build
  from, and MCA's skin, clothes, hair and face layers were hidden with the other extras while in a form. MCA's body
  layers now become the cloud's cubes (`McaBodyCubesMixin`, skipped without MCA; the face's passes stay out of the
  cloud), and they are no longer hidden in forms. This also fixes every other form (ball, block, wall, mob copy...) on
  MCA-look players, for you and for everyone watching you.
- First person: as a swarm the view drops back behind and a little above your cloud of cubes (never through a wall) and
  your own cubes are drawn, so you see yourself scatter, fly and pull back together; it slides back into your eyes as
  you reform (`look/SwarmView`). Third person is unchanged. "Swarm view" switch on the Nanites screen, or
  `/nano swarmview off`.
- Not played in game: MCA's layer hook and the view were checked by build and by reading MCA's classes only.
