# AGENTS.md

The repository's root `AGENTS.md` holds the rest, including the rule that the privacy page
describes the released build.

`site/` is the app's website at `breadcrumb.place`, an Astro project on GitHub Pages; the companion
viewer is a page of it, with its own README in `site/src/viewer/`. **The viewer's Protomaps key is
readable by anyone who opens the page**, so it is a key of its own (`pages.yml`). Every package in
`site/package.json` is a development dependency, because nothing in `node_modules`
reaches a visitor, and advisory alerts are filtered by that scope. The custom domain is a Pages
setting rather than a `CNAME` file, since the Actions deploy carries none.

**The site is written for a person deciding whether to put the app on their phone**: an Android
user, not a developer, who asks where location data goes before installing, because the app's
proposition selects for exactly that reader. They come for four things: what the app is, what it
looks like, what happens to their data, and how to get it. Every sentence answers one of those or
goes. An existing user returning for the viewer or the privacy page, and Google's review checking
the privacy-policy URL, read the same pages and need nothing more. Developers go to the repository,
which the site links and then stops; nothing on it names a build type, a script, a tool or a
mechanism, and nothing explains how the site or its screenshots were made. It is informational, not
a pitch. The privacy page is the policy Play's listing points at, so its URL is fixed.

**The copy is plain help-page prose, because that reader scans for answers rather than reads.** The
reader is *you* and the actor is *the app* or *your phone*. A sentence opens on its subject, carries
one fact, and stops; two facts joined by a semicolon are two sentences, and a merged pair is what
the copy has read as machine-written on. No inverted clauses ("Trips a short stop split can be
merged"), no appositions or balanced pairs, and no derivation's point of view: "when your stays
keep landing in the same spot, the app makes it a place", not "stays that keep landing in the same
spot form a place". The code's words stay in the code — *capture radius*, *fix*, *filter* — and the
reader's stand in for them. Copy written from the source or the README carries their habits, so
rewrite it rather than trim it.

**The privacy page and the landing page weigh correctness differently.** The privacy page is a
contract: every claim on it must hold against the code, and a qualifier that keeps a sentence true
("unless your Android backup holds a copy") stays however it reads. The landing page must be
correct too, but a fact is stated only as exactly as the reader needs it, and never as mechanics:
"the year behind it" over "the twelve months before it", a watch for leaving where you stopped over
a geofence and a probe. When accuracy and simplicity pull apart on the landing page, simplicity wins
as long as the sentence is not false.
