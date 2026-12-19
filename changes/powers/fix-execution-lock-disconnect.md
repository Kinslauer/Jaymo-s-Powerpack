# Execution locks are dropped when the victim logs out
- A downed player who disconnected while a mob was executing them left the lock (with both entities) in memory until the server stopped. It's now dropped on disconnect (`core/finisher/ExecutionLock`). Nothing changes in play.
- Built by PR checks; not played.
