<!-- Co-authored-by: OpenAI Codex <noreply@openai.com> -->
<!-- Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com> -->

# Wiki sources

GitHub hosts the live [wiki](https://github.com/AroundTeam2026/AroundApp/wiki) in a separate Git repository, `https://github.com/AroundTeam2026/AroundApp.wiki.git`, which does not support pull requests. This folder holds the sources of its longer pages, so a change to them is reviewed in a PR like code:

| Source | Live page |
|---|---|
| [Development-workflow.md](Development-workflow.md) | [Development workflow](https://github.com/AroundTeam2026/AroundApp/wiki/Development-workflow) |
| [Hard-parts.md](Hard-parts.md) | [The hard parts](https://github.com/AroundTeam2026/AroundApp/wiki/Hard-parts) |
| [Team-conventions.md](Team-conventions.md) | [Team conventions](https://github.com/AroundTeam2026/AroundApp/wiki/Team-conventions) |

The other pages, such as Home, are edited on the wiki directly.

## Publishing a change

1. Change the source here in a PR, and get it reviewed. Do not publish an unreviewed draft.
2. Once the PR is merged, clone or update the wiki repository, and copy the approved source over its page.
3. Check the page's diff, its links, and that it renders on GitHub. A new page also gets an entry under **How we work** on `Home.md`, keeping teammates' changes.
4. Commit with a Conventional Commit message and a `Co-authored-by` trailer, then push the wiki.

If a page went live before its PR was merged, update it again from the merged source, so a change made in review reaches the wiki too.

## Maintenance

When a rule or the code a page describes changes, update its source and the live wiki together. Code links are pinned to the commit each page names; recheck the excerpts and line numbers when moving a page to a newer commit. The sources link other wiki pages with absolute URLs, so they also render from this repository. Images go in as GitHub attachment URLs (`user-attachments`), not as files of this repository.
