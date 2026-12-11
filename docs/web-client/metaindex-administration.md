# Manage a search group in the browser

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--admin">Administration</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

A metaindex is a named group of existing indexes. It stores membership, ranking weights, and display settings. Each physical index retains its documents, lifecycle, and access policy. Administration requires `META_INDEX_MANAGE`. Definition edits require the group's owner or a subject that also has `SERVER_ADMIN`. Each membership edit additionally requires `INDEX_MANAGE` authority on the selected physical index. A person using the group can search only branches the server authorizes for that request. See the [definition and search authority boundaries](../search-server/metaindex-api.md#the-two-boundaries).

## Set up the disposable scenario

Use the [index lifecycle walkthrough](administrator-guide.md#create-and-open-an-index-in-a-disposable-deployment) to create and open two standard plain-text indexes. The exercised fixture used these values.

| Index identifier | Display name | Synthetic searchable text | Ordinary test account |
| --- | --- | --- | --- |
| `idx-handbook-a` | Handbook A | `handbook alphahandbook` | Can search this member through the group |
| `idx-handbook-b` | Handbook B | `handbook betahandbook` | Has no search grant on this member |

Load one prepared document in each index using the [prepared-ingest API](../search-server/physical-index-api.md#post-v1indexesindexiddocumentsput). In the fixture an administrator used a separate authorized credential to prepare the indexes and granted the ordinary account `INDEX_SEARCH` and `INDEX_READ_METADATA` on Handbook A only. The ordinary account had no direct physical-search delegation or console administration authority. Use separate browser sessions for the administrator and ordinary account.

## Create the group and add members

1. In the console, choose **Index management → Metaindexes**.
2. Under **Create metaindex**, enter identifier `docs-handbooks`, name **Operations handbooks**, and **Prefetch pages (1–10)** of `2`. Leave **Description** blank for this exercise. Select **Create metaindex** and confirm that the group opens with no members. Prefetch controls the requested initial retained window for eligible cached searches. It does not change the search page size.
3. In the group editor, choose **Handbook A** in **Add member**, enter **Weight** `1`, then select **Add member**. Repeat for **Handbook B**. The selector lists physical indexes eligible for the current manager. If an expected candidate is missing, verify your current index-management authority before trying again.
4. Change **Weight** on the Handbook B row to `1.5` and select that row's **Save weight**. Reload the page, reopen **Operations handbooks** in **Search groups**, and verify the two weights. The walkthrough independently read both unchanged membership IDs and the saved values `1` and `1.5`.

[![Metaindex editor for Operations handbooks showing Handbook A with weight 1 and Handbook B with weight 1.5.](assets/screenshots/console-metaindex-members-desktop.png)](assets/screenshots/console-metaindex-members-desktop.png)

*Figure 1. The group after reopening it in the Chromium desktop console. The 1440 × 838 crop of the 1440 × 900 capture retains the saved member weights and member actions.*

Weights adjust ranking across eligible branches. They do not grant access or guarantee a particular order. If a save fails because the definition is stale, use **Reload**, reopen the group, check what changed, and reapply only the intended edit. The service uses the same unavailable response for stale and denied changes, so a failed save alone cannot identify its cause. See [optimistic concurrency and mutation responses](../search-server/metaindex-api.md#delete-the-definition).

## Verify the ordinary account's view

In the separate ordinary session, choose **Operations handbooks** in **Index** and search for `handbook`. The console setup had two members, but this session received one hit. A second query for `betahandbook` returned zero visible hits. The discovery response offered only the named group, with no membership or weights, and the ordinary session's administrative detail request returned HTTP `404`. The authorized audit read verified the audit chain and recorded committed federated searches for the ordinary subject. See the [search user guide](user-guide.md#search-a-named-group).

## Remove a member or delete the definition

1. In the manager session, select **Remove member** on the Handbook B row. Check that the group still contains Handbook A.
2. Select **Delete this definition only**, then **Delete definition**. Confirm that the group disappears from **Search groups**. After a reload, the ordinary account no longer has the group as a search target.
3. Verify the physical indexes independently. An administrator with direct-search authority queried both indexes after deletion. Each still returned its fixture document.

| Action | Observed server result |
| --- | --- |
| Create the group | HTTP `201`, empty definition |
| Add Handbook A and Handbook B | Two HTTP `200` updates with separate revisions |
| Save the Handbook B weight | HTTP `200`, independent readback of `1.5` |
| Search as the ordinary account | HTTP `200` with one visible hit for `handbook`, zero for `betahandbook` |
| Remove Handbook B, then delete the definition | HTTP `200` for member removal, HTTP `204` for definition deletion |
| Verify cleanup | Administrative group inventory empty, ordinary search targets empty, one direct hit from each physical index |

The exercise used the production Angular build, Chromium, and an isolated standalone Search Server with local password and TOTP accounts on one browser origin. Administrative readback used the authorized HTTP interfaces. The example verifies the stated fixture's access boundary and cleanup.
