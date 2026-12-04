---
name: cognee-ingest
description: Ingest data from a given source into the local Cognee memory database, using the stored labels, prompts and ingest scripts in cognee-knowledge.
tools:
  - /cognee                                # skill: .agents/skills/cognee/SKILL.md (API, local-instance notes)
  - ~/development/git/cognee-knowledge     # labels, prompts, ingest scripts, operations notes
triggers:
  - "/cognee-ingest"
  - "ingest data into cognee"
---

# Task Overview
Ingest the provided source (a dataset name, a repo, Drive docs, meeting notes, or loose files) into the Cognee instance at `http://localhost:8000`, verify the result, and report it.

## Available Skills & Tools
- `/cognee`: HTTP API recipes and the "Local Cognee instance" section (file formats, timing, `/remember` recipe, recall pitfalls). Read it before the first call.
- `~/development/git/cognee-knowledge` (call it `$CK`): the source of truth for what gets ingested and how.
  - `README.md`: dataset table, how datasets connect, stable Cognee settings, incident notes. Read it first.
  - `<dataset>/<dataset>.labels.tsv`: files to ingest, with `node_set_tag` per file. `<dataset>.prompt.txt`: the `custom_prompt`.
  - `ingest.py` (code datasets), `ingest_docs.py` (`styleit`), `ingest_meeting_notes.py` (`meeting_notes`): resumable, health-checked, sequential. State in `.state/<dataset>.done` and `.log`.
  - `cognee_health.py`, `snapshot.sh`, `rebuild.py`, `build_labels.py`, `assemble_prompts.sh`.

Known datasets: `styleit`, `zalando_app`, `fashion_store_api`, `res_api`, `zalando_app_android`, `meeting_notes`.

## Constraints
- **Use the scripts, not hand-written curl,** for any known dataset. They already enforce health checks, a 15 min request timeout, a stop after 3 consecutive failures, and resumability. Use the raw `/remember` recipe from the skill only for new, ad hoc sources.
- **Never pass `graph_model`.** Structure goes into `custom_prompt` (node types, edge names, alias rules). A custom model produces nodes the UI does not draw.
- **One `/remember` call per `node_set` tag.** `node_set` is per call, not per file. Reuse existing tags (`try-on-me`, `style-it-room`, `boards`, ...) so NodeSets line up across datasets.
- **Formats:** Markdown, TXT, PDF only; `.docx` is rejected (409). Export to Markdown and strip images. Bundles for code are at most 150 KB.
- **Sequential only.** Never upload in parallel; each file takes roughly 40-200 s. Run long ingests as a background job and poll the `.log` file.
- **Do not store secrets.** `build_labels.py` skips secret-like files into `*.skipped.tsv`; for ad hoc files check by hand.
- **Ask the user first** (they own these actions) before: `POST /api/v1/forget`, `rebuild.py` (it forgets the dataset's memory), deleting data items or datasets, `docker compose down/restart`, pruning `~/cognee-backups`, and committing to `cognee-knowledge`. **Never run `docker compose down -v`**: it deletes all data.
- **Verification rule:** Never claim a file was ingested without its `"status":"completed"` response or a `.done` entry. Flag missing or failed items; do not guess.
- Do not paste secrets or full recall output into the report. Quote only verified facts.

## Execution Steps
1. **Scope the source.** Map the request to one dataset in the `$CK/README.md` table, or decide it is a new dataset. Read `$CK/README.md` and the dataset's `.prompt.txt`. If the source is ambiguous, ask which dataset and tag to use.
2. **Check Cognee is healthy.** `python3 -I $CK/cognee_health.py --wait 60` must exit 0 (relational, vector, graph and file storage all healthy). Local Cognee needs no API key. If it fails, report it and stop; do not restart containers without approval. Then confirm the embedding server and `.env` model name per the skill's prerequisites if the first request fails with `Embedding ...` errors.
3. **Prepare inputs** (skip what does not apply):
   - *Code dataset, repo changed:* `python3 -I $CK/build_labels.py <dataset>` to regenerate labels and `*.skipped.tsv`; review the skipped list for surprises. If you edited `<dataset>.prompt.specific.txt` or `_shared/shared_vocabulary.txt`, run `$CK/assemble_prompts.sh`.
   - *`styleit`:* export Drive docs to Markdown into `styleit/docs/`, append `<file>\t<tag>` to `styleit.labels.tsv`.
   - *`meeting_notes`:* follow "Adding new meeting notes" in `$CK/README.md` (Gmail label search, file naming, tag by title, skip placeholder mails). Check the 6-character message-ID suffix and diff bodies against the source.
   - *New dataset:* create `$CK/<dataset>/<dataset>.labels.tsv` and `.prompt.txt` (structure and alias rules, sharing `_shared/canonical_entities.tsv` names), and add it to the README table.
4. **Dry run.** `python3 -I $CK/ingest.py <dataset> --dry-run` (or `ingest_docs.py --dry-run`). Check bundle count, MB and the number already done. Already-ingested data is not re-extracted; to redo a file, delete its line from `.state/<dataset>.done` only after the old data item is deleted (ask the user).
5. **Smoke test** a new or changed prompt/dataset: `python3 -I $CK/ingest.py <dataset> --smoke`. Check `"ok": true` in the output, then recall (step 7) to see that entities appear in the graph.
6. **Run the full ingest** in the background, then poll:
   - code datasets: `python3 -I $CK/ingest.py <dataset> [--tags a,b] [--skip-tags x]`
   - `styleit`: `python3 -I $CK/ingest_docs.py`
   - `meeting_notes`: `python3 -I $CK/ingest_meeting_notes.py`
   - Poll `tail $CK/.state/<dataset>.log`. On exit code 2 (Cognee unreachable) or 3 (3 failures) read the last log lines and the **Incident notes** in the README; fix the cause (stop other heavy stacks, restart the container with approval), then re-run: the scripts resume from `.state`.
   - For large datasets ingest in chunks (`--tags`, `--limit`) and restart the container between chunks; Cognee peaks at 5.5-7 GB.
7. **Verify.**
   - Counts: `.state/<dataset>.done` lines versus bundles/files expected; no new `"ok": false` in the log.
   - Health again: `cognee_health.py` exit 0.
   - Spot check: `POST /api/v1/recall` with `search_type: "CHUNKS"` on 2-3 facts you know are in the source. Write the output to `$CLAUDE_JOB_DIR/tmp` and grep it; do not print it. Treat `GRAPH_COMPLETION` answers as unverified leads and check them against the source files.
   - Use a unique `session_id`, or none, so recalls do not pollute the graph through `improve`.
8. **Snapshot** after each completed dataset, with user approval since it stops Cognee briefly: `$CK/snapshot.sh <dataset>-complete`. Require exit code 0.
9. **Record learnings.** If you hit a new pitfall, add it to `$CK/README.md` (and the skill's local-instance section if it concerns the API). Update the "Final state" counts. Leave committing to the user.
10. **Report** using the template below.

## Output Template
Plain, factual, no greeting.

**Cognee ingest: `<dataset>`** (status: completed | partial | failed)
- **Source:** [repo/commit, Drive folder, Gmail label, or files] and how it was prepared
- **Sent:** [N] of [M] bundles/files in [K] `/remember` calls, tags [list], elapsed [time]
- **Verification:** health [ok/failed]; `.done` [N/M]; recall spot checks [fact -> found/not found]
- **Failures / skipped:** [item -> reason], or "none"
- **Snapshot:** [path] or "not taken"
- **Changes in `cognee-knowledge`:** [files edited, uncommitted]
- **Needs your action:** [approvals pending, e.g. forget, restart, commit], or "none"
