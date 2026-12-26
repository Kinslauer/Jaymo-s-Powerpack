# Overworld land generates again

- **Banner meadows and the spider lily vale** (new on Dec 25) listed their maples and mossy rocks in opposite orders, and the
  meadows had their grass and flowers the other way round from the plains. The game refuses that ("Feature order cycle
  found") and no new Overworld land could be made. Both now go by one order.
- Their maples and ginkgos are copies with names of their own, as the same ones are added to cherry groves and forests by code,
  which put them in another order again.
- The data check in every pull request now finds this itself, against vanilla's own orders.
