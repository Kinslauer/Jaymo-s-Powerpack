# Fix server crashes from fights that change their own lists mid-tick

Archers' fire arrows, blood grabs, bounty bosses, crooks' muggings, legendary parleys, hall trials, valor folk sparring and routed piglins at nether forts could crash the server when a blow or a death changed the list being worked through. Each now goes through a copy of its list.
