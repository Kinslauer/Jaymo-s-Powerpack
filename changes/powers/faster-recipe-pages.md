# Alchemy recipe pages - quicker to fill on joining a world
- **Joining a world**: the recipe viewer's (JEI's) Infusion Altar and Crucible pages look their ingredients up by name or
  tag (`client/jei/SpecItems`) where they used to try every item in the game against each of the 122 recipes. Andy's
  single-player log of 2027-01-01 had that among the top stacks of a 33 second freeze on joining.
- The pages show the same items in the same order; game test `RecipeItemsTests` holds them to what the altar and crucible take.
- Not played, and the time saved isn't measured in the full pack.
