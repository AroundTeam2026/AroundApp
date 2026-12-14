<!-- Co-authored-by: OpenAI Codex <noreply@openai.com> -->

# Wiki publication: team conventions

Review source for [#879](https://github.com/AroundTeam2026/AroundApp/issues/879). GitHub hosts the live wiki in a separate Git repository, which does not support pull requests. This source makes the proposed page reviewable before publication.

## After review

1. Use the approved revision of [Team-conventions.md](Team-conventions.md).
2. Clone or update `https://github.com/AroundTeam2026/AroundApp.wiki.git`. Copy the approved page to `Team-conventions.md` in that checkout.
3. Edit the latest wiki `Home.md`, preserving teammates' changes. Under **How we work**, add this entry:

   ```markdown
   - **[Team conventions](Team-conventions)**: naming, MVVM boundaries, test fakes and tags, strings, theme tokens, verification and commits, with examples from the code.
   ```

4. Acknowledge the contributor at the top of the edited Home page, following the wiki's HTML-comment convention. Check the page, links and Home diff; commit the two wiki files with a Conventional Commit message and a `Co-authored-by` trailer, then push the wiki update.
5. Verify the published page and Home link, record the publication on #879, and complete its acceptance checklist before closing it.

The review PR references #879; it does not automatically close it because wiki publication is still required. Do not publish the unreviewed draft.

## Maintenance

When conventions change, update this source and the live wiki together. The examples identify their reviewed app revision; recheck code excerpts and line links when refreshing that revision. The source uses absolute links to existing wiki pages so it also renders from the application repository.
