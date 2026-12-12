# Use the browser administrator console

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--admin">Administration</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
</div>

## Enter the console

Navigate to `/console` on the same origin as the search page. Sign in with an account authorized for the console. An anonymous session sees an access message and a **Return to search** link.

[![EGOTHOR administrator console at desktop width, showing that features are available only to authorized administrators.](assets/screenshots/console-anonymous-desktop.png)](assets/screenshots/console-anonymous-desktop.png)

*Figure 1. The console prompts an anonymous visitor to return to search.*

Sign in from the [user page](user-guide.md), then return to the console. The route is lazy loaded and its navigation entries are filtered by capability hints. Disabled or absent entries should prompt an authority review, not a local browser workaround. A section identifier in the URL selects a console page, so a bookmarked section can reopen after refresh when the current session still has access.

[![Authenticated console desktop overview with navigation groups and READY liveness and readiness summaries.](assets/screenshots/console-authenticated-desktop.png)](assets/screenshots/console-authenticated-desktop.png)

*Figure 2. A signed-in administrator can see the operations overview and readiness summary.*

??? note "Session screenshots and scope of live verification"
    Figure 1 comes from a 1440 × 1000 capture in the isolated document-server Compose profile. Its 1440 × 415 PNG crop ends below the privacy notice and retains the original pixels. It records an anonymous UI state. Figure 2 is a 1440 × 857 desktop image from a disposable local-admin password and TOTP session, which displayed `SUCCESS` and `READY`.

    The standalone walkthroughs cover index creation and opening, ordinary-user denial, planned closure and reopening, and both outcomes of a consistency check. The label-policy capture shows the form before submission.

## Choose the task

The console shows actions available to your session. After an action, refresh the relevant view and confirm the resulting state.

| I want to | Where to go | What to check |
| --- | --- | --- |
| Check whether the service is ready | **Overview and operations → Health and readiness** | Check readiness separately from liveness. Open **Active requests** or **Server diagnostics** for more detail. |
| Create an index | **Index management → Create index** | The new index appears as `CLOSED` in **Indexes**. |
| Open or close an index | **Index management → Indexes → View** | Refresh the row to confirm `OPEN` or `CLOSED`. Check search access separately with the intended user's permissions. |
| Create or change a search group | **Index management → Metaindexes** | Refresh the group and its visible members. Use a separate search account to check the results it can see. |
| Change a role or end a session | **Security administration → Roles and permissions** or **Browser sessions** | Refresh the assignment or session inventory and check the affected user's access separately. |
| Change index or source policy | **Access policy**, then the relevant policy page | Read back the saved policy and check the expected allowed and denied outcomes with separate subjects. |
| Inspect credentials or sign-in bindings | **Identity and credentials → API keys** or **External identity bindings** | Refresh the inventory and inspect the intended credential or binding. Use session status for a trusted-proxy check. |
| Bind an analyzer template | **Pipelines and keys → Index template bindings** | Before **Confirm bind**, check the version and compare the selected fingerprint with the preview. Then check the success notice and the expected index and state in **Binding result**. |
| Review an audited action | **Audit → Audit summaries** | Find the record by request ID and check its outcome. |

Use the [metaindex administration walkthrough](metaindex-administration.md) to create a named search group, manage its members, and verify search under a separate account.

Use the [browser session walkthrough](browser-session-administration.md) to distinguish ending one browser session from ending every current session for a subject.

Use the [local role walkthrough](local-role-administration.md) to grant and revoke direct-search delegation and verify its effect separately from the index's access policy.

For **Create index**, use the supported standard preset and select a real owner. Expect `CLOSED` after creation. Open the index as a separate action when the operator policy permits, then refresh **Indexes** to confirm `OPEN`. To confirm that an ordinary user can search it, run a known query in a separate session with that user's permissions.

[![Authenticated Indexes section listing idx-docs-demo as OPEN and Available with a View action.](assets/screenshots/console-indexes-desktop.png)](assets/screenshots/console-indexes-desktop.png)

*Figure 3. The index list shows the open demo index for the signed-in administrator.*

For **Access policy**, review the effective label ranks and compartment sets before editing; record a reason and test one allowed and one denied subject after the change. The console's controls do not override the [server security model](../search-server/security-model.md). Index-level security and document-server source-object policy are separate decisions. Never downgrade a label merely to make a demonstration search pass.

[![Authenticated Labels and integrity policy section showing confidentiality and integrity review forms and the level registry replacement area.](assets/screenshots/console-labels-desktop.png)](assets/screenshots/console-labels-desktop.png)

*Figure 4. Review the labels and integrity policy before submitting a change.*

??? note "Index-policy and screenshot evidence"
    Figures 3 and 4 are 1440 × 857 desktop images from the isolated demo. The `idx-docs-demo` row showed `OPEN` and search available for the test administrator. Other subjects can see a different state or no row. The rank `0` and rule names shown in the policy form are fixture values. The form was left unsubmitted.

    Search still depends on accepted-authentication policy, BLP, Biba, compartments, conflict rules, ACL/RBAC, and runtime state. See the [API administration procedure](../search-server/administration.md).

For **Pipelines and keys**, use [Preview and bind a pipeline template](#preview-and-bind-a-pipeline-template) to review a version before binding a compatible snapshot. Key inventory shows safe metadata. Move API credential material to an approved secret manager at creation time and keep it out of screenshots and audit logs.

For **Audit**, use bounded, redacted summaries and request IDs. The UI is not a raw audit log export or a backup. Operational retention and recovery belong to the [server operations guide](../search-server/operations.md).

## Confirm a mutation

For an example of a keyboard-operated review, follow [browser-session invalidation](browser-session-administration.md#invalidate-one-session). Review the scope before activating a confirmation button.

After any console action, inspect the displayed safe success or failure response, refresh the corresponding list/detail view, and verify effective backend state. A stale browser view or optimistic UI transition is not evidence that a persistent change was committed. If an operation is denied, use the closed error code and request ID to check required capability, current session, index state, labels, and provider readiness. Do not repeatedly submit a mutation with guessed identifiers or credentials.

## Create and open an index in a disposable deployment

This walkthrough used the production Angular build, a fresh standalone Search Server in `PRODUCTION` mode with `REQUIRED` access control, and one local origin serving the UI and forwarding `/v1`. Chromium used two isolated browser contexts. Both subjects signed in through the local password and TOTP route. Only the first subject had administrator authority. The four images below are pixel crops of real 1440 × 900 desktop captures, retaining the original pixels.

### Start with an empty index list

With the administrator signed in, open **Index management → Indexes**. The fresh fixture shows **No visible indexes**. In an existing installation, the same message describes the current session's visible inventory and cannot establish that the server has no indexes.

[![Signed-in administrator viewing an empty index list with Create index available in the navigation.](assets/screenshots/console-indexes-empty-desktop.png)](assets/screenshots/console-indexes-empty-desktop.png)

*Figure 5. Index inventory before creation. The 1440 × 505 crop retains the empty state and the Index management navigation.*

### Create the index

1. Open **Create index**. Supply the test ID `idx-console-witness` and display name `Console witness`.
2. Select the disposable administrator account as **Owner subject**. This console form fixes the schema preset to `STANDARD_PLAIN_TEXT_V1`.
3. Submit **Create index**. The backend returned `201` and the console reported `CLOSED`. Expect this state before the separate open operation.

[![Create index form after submission showing that idx-console-witness was created in CLOSED state.](assets/screenshots/console-index-created-desktop.png)](assets/screenshots/console-index-created-desktop.png)

*Figure 6. Successful create response. The form clears its inputs and reports the state of the new index. The published crop is 1440 × 592.*

### Open and verify

Return to **Indexes**, choose **View** on the new row, then choose **Open**. The backend returned `200`. The console updated the row and detail panel to `OPEN`. Opening the index makes a serving handle available. A permitted search still depends on the subject and index policy.

[![Index detail panel with idx-console-witness in OPEN state and the Open, Close, Diagnostics and Fsck actions visible.](assets/screenshots/console-index-opened-desktop.png)](assets/screenshots/console-index-opened-desktop.png)

*Figure 7. The row and detail panel after the open operation. The published crop is 1440 × 660.*

The test independently read `GET /v1/indexes` with the bootstrap administrator credential and found the new row in state `OPEN`. An authorized `GET /v1/security/audit-events?limit=100` returned a valid chain and the browser administrator's `INDEX_LIFECYCLE` records with `SUCCESS / CREATED` and `SUCCESS / OPENED`. Use the actor, event details available to the installation and closed outcome to tie the readback to your operation. The [audit API reference](../search-server/audit-events-api.md) explains the redacted projection.

### Verify denial with the ordinary account

In a separate browser context, sign in with the ordinary local account and open `/console?section=indexes`. The session remains signed in. The console reports that it is unavailable for this session and presents **Return to search**. In the same browser context, the test observed `adminCapabilities.adminConsole: false` on `GET /v1/session/current`. A separate request for the created index, `GET /v1/indexes/idx-console-witness`, returned `404` under that account. The ordinary account received no successful detail response.

[![Console denial for an authenticated local account, with a sign-in badge and Return to search link.](assets/screenshots/console-reader-denied-desktop.png)](assets/screenshots/console-reader-denied-desktop.png)

*Figure 8. An ordinary subject signed in with password and TOTP has no console access. The 1440 × 352 crop retains the session badge, denial and privacy notice.*

| Observation | Result from the run |
| --- | --- |
| Administrator submits **Create index** | `POST /v1/indexes` → `201`, console `CLOSED` |
| Administrator selects **Open** | `POST /v1/indexes/idx-console-witness:open` → `200`, console `OPEN` |
| Separate administrator readback | `GET /v1/indexes` → `200`, fixture index `OPEN` |
| Audit inspection | Valid chain, `INDEX_LIFECYCLE` success for create and open |
| Ordinary subject opens console and requests the index directly | Logged-in denial screen, index detail HTTP `404` |

## Take an index out of service and verify its state

Use **Close** for a planned pause in serving. Schedule the interruption with the operator responsible for the index and verify that the selected row is the intended target. This walkthrough used the same local authentication and standalone deployment profile as the create-and-open walkthrough, against a fresh instance of the fixture. The index held one synthetic record containing `witnessmarker`.

1. In **Index management → Indexes**, find the target and choose **View**, then **Close**. Wait for the state to become `CLOSED`. The detail panel should show search as unavailable. If closure reports a busy operation or times out, refresh and check the effective state before retrying.
2. With the same index selected, choose **Diagnostics**. Read **Status** and **Readiness** separately. `SUCCESS` means the diagnostic request completed. In this run the catalog was `READY` and the index runtime was `DEGRADED` with reason `RUNTIME_DEGRADED`, consistent with the planned closure.
3. If the pause is complete and no validation or recovery is pending, choose **Open**. Verify that the row is `OPEN`, then run a known query under a permitted search account. The same query returned one hit both before closure and after reopening. The independent index inventory confirmed `CLOSED` with `maySearch: false`, then `OPEN` with `maySearch: true` for the administrator credential.

[![Index details after closing the fixture, showing search unavailable and a diagnostic result with catalog ready and index runtime degraded.](assets/screenshots/console-index-diagnostics-desktop.png)](assets/screenshots/console-index-diagnostics-desktop.png)

*Figure 9. Diagnostics after planned closure. The 1440 × 837 crop retains the closed state and the diagnostic components from the original 1440 × 900 Chromium capture.*

## Validate an index with Fsck

**Fsck** runs a consistency check that takes the target out of service. Use it in an approved maintenance window with a recovery path. The server closes any serving handle, runs the resident check and evaluates its aggregate status. In the walkthrough, a passing check on an open, empty index left it `CLOSED` and eligible for a separate **Open**. A check that does not pass can leave it `OFFLINE` and unable to reopen normally. See the [resident consistency checks](../kernel/validation-and-assurance.md) and [operational routes](../search-server/physical-index-api.md#lifecycle-and-operational-routes).

1. In **Indexes**, choose **View** for the target, then **Fsck**. Wait for the operation response. Record the request ID if the console reports a failure.
2. Read the row after the console finishes reloading the inventory. If inventory loading fails, use **Refresh** to retry the read.
3. When the check reports `FSCK_PASSED` and the row is `CLOSED`, reopen it only when the maintenance window permits. Verify a known permitted search. If the console reports a failure and the row is `OFFLINE`, keep the index out of service. Use the request reference to locate the `FSCK_FAILED` outcome in authorized audit evidence. See [server incident guidance](../search-server/operations.md#incident-decision-table).

| Observed check | Browser request outcome | Independent inventory |
| --- | --- | --- |
| Empty index, initially open | HTTP `200`, `SUCCESS`, `FSCK_PASSED` | `CLOSED`, search unavailable. Opened separately. |
| One-document index, optional full-hash accelerator absent | HTTP `200`, `SUCCESS`, `FSCK_PASSED` | `CLOSED`. Explicit reopening restored the known search hit. |
| One-document index with a required liveDocs file withheld in the disposable fixture | HTTP `503`, `FSCK_FAILED` | `OFFLINE`, search unavailable. |

[![Console failure notice with a request reference above the automatically reloaded inventory, where the fixture index is offline and unavailable for search.](assets/screenshots/console-index-offline-desktop.png)](assets/screenshots/console-index-offline-desktop.png)

*Figure 10. Failure notice and automatically reloaded inventory after the failed check. The 1440 × 770 crop shows the request reference and persisted offline state in the original 1440 × 900 Chromium capture.*

The product-level gate requires a resident `OK` result to pass. Confirmed absence of the optional full-hash accelerator is informational, so it leaves an otherwise valid index eligible to reopen. The missing required liveDocs file produced the blocking outcome in Figure 10. The browser reports the failure and its request reference. In the verified audit, the operational event records `FSCK_FAILED` with outcome `FAILURE` and the lifecycle event records `FSCK_FAILED` with outcome `SUCCESS` because the transition to the blocked state was published.

## Preview and bind a pipeline template

Use this walkthrough to preview a stored template and bind its compatible snapshot to a disposable standard-preset index. Sign in with authority to list and simulate pipeline templates, use the chosen template, and configure the target index. The test used the built-in **Plain text default** (`plain-text-default`, active version 1) and the closed `idx-console-witness` index created with `STANDARD_PLAIN_TEXT_V1`. Use the version and fingerprint shown in your own console. The [pipeline HTTP reference](../search-server/pipeline-api.md#authority-and-execution-boundary) describes the operation-specific permissions and rejection cases.

### Preview synthetic input

1. Open **Pipelines and keys → Pipeline templates**. In the template list, check the template ID, state, version and descriptor fingerprint. Choose **Refresh** if the list needs updating.
2. Under **Simulate stored template**, choose **Plain text default**, enter `Alpha BETA` in **Simulation input**, and choose **Simulate**. Use synthetic text because the sample is sent to the server for preview.
3. Check **Simulation result**. The walkthrough returned **Tokens: 2**, **Diagnostics: 0**, **Truncated: false**, and term spans `0–5` and `6–10`. These are start-inclusive, end-exclusive UTF-16 offsets in the trimmed sample. The console cleared the input and displayed token kinds and offsets. The HTTP response contained the normalized strings `alpha` and `beta`. The preview tests the simulator's behavior on the sample. It cannot certify indexing or search behavior for a corpus.

[![Pipeline simulation panel showing a cleared input and two term spans with zero diagnostics and no truncation.](assets/screenshots/console-pipeline-simulation-desktop.png)](assets/screenshots/console-pipeline-simulation-desktop.png)

*Figure 11. Stored-template preview after submission. The 1140 × 415 detail is a pixel crop of a 1440 × 900 Chromium desktop capture.*

### Review and confirm the binding

1. Open **Pipelines and keys → Index template bindings**. Choose the intended **Index**, then choose the active **Template**. The selection fills **Version** and **Descriptor fingerprint**. Simulation resolves the latest stored version by template ID. To bind the descriptor you previewed, compare the full **Descriptor** fingerprint from the simulation result with the binding fingerprint before continuing. On desktop, hover over a clipped fingerprint in the simulation result to read its full value.
2. Choose **Review binding** and check the index ID, template ID and version. Choose **Back** to cancel, or **Confirm bind** to submit. In the walkthrough, returning with **Back** sent no binding request and left the index configuration unchanged.
3. After confirmation, check the success notice and **Binding result**. The index was still `CLOSED` after the binding. Opening the index is a separate action. An accepted binding stores a detached index-local snapshot and leaves the existing field definitions intact. Changes to the global template do not rewrite that snapshot or reprocess indexed documents. Treat a plan to change the analyzer identity as a separate index-creation and reindexing procedure.

[![Index template bindings panel showing a successful binding of version 1 and the index still closed.](assets/screenshots/console-pipeline-bound-desktop.png)](assets/screenshots/console-pipeline-bound-desktop.png)

*Figure 12. Binding confirmation for the standard-preset fixture. The 1440 × 730 crop retains the selected index, template, version, fingerprint field and resulting state from the 1440 × 900 Chromium capture.*

### Verify the outcome

| Action | Observed server result |
| --- | --- |
| Simulate the stored template | HTTP `200 SIMULATED`, two terms, zero diagnostics, no index configuration change |
| Review and choose **Back** | No bind request and no configuration publication |
| Confirm the reviewed binding | HTTP `200 BOUND_PIPELINE`, index still `CLOSED` |
| Read back the binding in the disposable fixture | Configuration sequence advanced once, snapshot source ID, version and fingerprint matched the selected version, field definitions matched their prior values |
| Read the authorized audit summaries | Valid chain with `PIPELINE_CHANGE / SUCCESS / SIMULATED` and `INDEX_LIFECYCLE / SUCCESS / PIPELINE_CHANGED` for the administrator |

If binding fails, check the selected index, template state, version and fingerprint. Preserve the request reference, and ask an authorized operator to check the [audit summaries](../search-server/audit-events-api.md) before resubmitting. The independent evidence above included read-only inspection of the isolated server's stored configuration. Use the supported console and audit interfaces in an operating deployment.

## Manage template availability and preview policy

These are two separate controls. A template's **state** determines whether its version can be bound to a new index. A component's **simulation policy** determines whether a preview can return results for a descriptor that uses that component. Use a disposable deployment for this exercise. Updating the policy of a shared component affects previews of every template that uses it. See [pipeline administration authority](../search-server/pipeline-api.md#authority-and-execution-boundary).

### Activate a stored draft

Start with a disposable draft created through the [template API](../search-server/pipeline-api.md#create-a-draft). The walkthrough used `docs-lifecycle-preview` with `plain-text` and `lowercase` and omitted the optional description. The browser manages the state of a stored version. Use the template API to create or edit the descriptor.

1. Open **Pipelines and keys → Pipeline templates**. In **Templates**, locate the draft and check the ID and version. If needed, use **Refresh** to reload the inventory.
2. Select **Confirm selected template** on that row, then choose **Activate**. Verify that the row is `ACTIVE` and version 1. This makes the version eligible for a new binding, subject to index authorization and compatibility.

### Change what a component can preview

1. While `docs-lifecycle-preview` is still active, run **Simulate stored template** with `Alpha BETA`. With `lowercase` allowed, the walkthrough returned two terms.
2. Find **Component simulation policy**. Choose `lowercase` in **Component**, choose `PROHIBITED` in **Policy**, select **Confirm selected component policy update**, then choose **Update policy**. Check **Components** for the saved policy and run the same preview. The server returned HTTP `422 SIMULATION_PROHIBITED`. The console gave a request reference, cleared the sample, and removed the result of the prior preview.
3. Select the same component, choose `ALLOWED`, confirm the change, and run the same preview again. The walkthrough returned two terms. Changing this policy does not alter a stored analyzer definition or an index-local snapshot.

[![Component simulation policy form after saving PROHIBITED for lowercase, with the confirmation checkbox reset.](assets/screenshots/console-pipeline-policy-desktop.png)](assets/screenshots/console-pipeline-policy-desktop.png)

*Figure 13. Component policy form after the administrator applied the prohibition. The 1120 × 178 detail is cropped from a 1440 × 900 Chromium desktop capture.*

### Deprecate and disable the same version

1. Return to the test template's row, select **Confirm selected template**, and choose **Deprecate**. Verify `DEPRECATED`. A deprecated version is ineligible for new bindings. With its components allowed, the walkthrough could still preview the template.
2. Confirm the same row again and choose **Disable**. Verify `DISABLED`. The current transition graph provides no path from this state back to `ACTIVE`. A subsequent preview returned HTTP `422 DESCRIPTOR_REJECTED` with audit reason `TEMPLATE_NOT_USABLE`. Existing index-local snapshots are separate from the global template state.

[![Templates table showing Docs lifecycle preview at version 1 in DISABLED state, with the two built-in templates still active.](assets/screenshots/console-pipeline-lifecycle-desktop.png)](assets/screenshots/console-pipeline-lifecycle-desktop.png)

*Figure 14. Version 1 after the final lifecycle transition. The 1120 × 266 detail is cropped from a 1440 × 900 Chromium desktop capture.*

The browser sent three lifecycle updates, each returning HTTP `200 UPDATED`. Independent template detail reads verified the state after each transition, the original descriptor fingerprint, and eligibility for new binding only while the version was active. Independent component inventory reads verified both policy values. The authorized [audit read](../search-server/audit-events-api.md) reported a valid chain and distinguished `ACTIVATED`, `DEPRECATED`, `DISABLED`, policy `UPDATED`, and the denied preview reasons `SIMULATION_PROHIBITED` and `TEMPLATE_NOT_USABLE`. At a 390-pixel viewport, the policy form's **Update policy** button fit without horizontal page scrolling.

**Evidence trail** · Standalone Chromium walkthroughs with the production Angular build, independent management inventory and audit reads, isolated configuration and resident readback, and the Angular console route, API adapter and component tests. Custom-analyzer deployment, label changes and external sign-in still require separate acceptance evidence.
