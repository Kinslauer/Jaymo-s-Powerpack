# Server log names the datapack functions that cost the most

- Every 5 minutes the server log gets one `[functions]` line: how much of the time datapack functions took, and the 12 costliest functions with their run counts, so the pack behind datapack lag can be named (`core/FunctionTimes`, `mixin/freeze/FunctionTimesMixin` on `ServerFunctionManager.execute`). Nothing is written while functions took under 0.1 s in the window.
- Built; not played.
