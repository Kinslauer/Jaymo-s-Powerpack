# tester pack - Immersive Hair Growth downloads from CurseForge's CDN
- **Tester pack**: Prism stopped at "Failed file downloads: Immersive Hair Growth" on launch, because packwiz can't get
  that file through CurseForge's API. Its packwiz entry now downloads it straight from CurseForge's CDN
  (`immersivehairgrowth-0.6.0_Alpha.jar`, the same SHA-1 as the jar the build uses), as the MCA Default Medieval
  resource pack already does. Nothing is re-hosted; the CurseForge import is unchanged.
- How: a `packMods` entry can carry `cdn: "<its file name on CurseForge>"`; `packwizList` passes it on and
  `tools/packwiz_pack.py` writes a CDN `url` for it instead of `mode = "metadata:curseforge"`.
- Checked: the CDN file's SHA-1 matches the pack's (788559fa...), and a dry run of packwiz_pack.py writes the CDN entry.
  Not checked: a Prism launch with the new pack.
