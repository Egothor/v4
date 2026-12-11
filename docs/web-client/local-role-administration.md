# Delegate direct search with a local role

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--admin">Administration</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
</div>

An identity role can permit a subject to request direct physical-index search. When the request reaches the selected index, the server also applies that index's access policy. This walkthrough separates those decisions by holding index permissions constant and changing a single role assignment.

## Prepare two disposable indexes

Have an operator authorized to create, open, seed and configure access on physical indexes prepare this fixture. Create and open two standard plain-text indexes using the [index lifecycle walkthrough](administrator-guide.md#create-and-open-an-index-in-a-disposable-deployment). Use the [prepared-ingest API](../search-server/physical-index-api.md#post-v1indexesindexiddocumentsput) to give each index one synthetic document containing `handbook`.

| Index identifier | Display name | Index-local grants to the ordinary subject |
| --- | --- | --- |
| `idx-handbook-a` | Handbook A | `INDEX_SEARCH` and `INDEX_READ_METADATA` |
| `idx-handbook-b` | Handbook B | No grant |

Use the [index ACL procedure](../search-server/index-security-api.md#owner-and-discretionary-grants) to set the Handbook A grants. The fixture used a separate local test account with no direct-search delegation and no other applicable index grants. Before changing its roles, sign in as that account in a separate browser context and verify that neither physical index appears as a target. Use [local identity administration](../search-server/identity-administration-api.md#authority-and-state-boundaries) for the authority requirements.

## Create and assign the role

1. In the standalone console, sign in with `SECURITY_ADMIN` or `SERVER_ADMIN`. Open **Security administration → Roles and permissions**. Check **Permission catalog** for `INDEX_SEARCH_DIRECT`.
2. Under **Create role**, enter **Role id** `docs-direct-search` and **Permissions** `INDEX_SEARCH_DIRECT`, then select **Create role**. Verify that the new role is enabled and contains only the intended permission. A separate sign-in by the ordinary subject still showed no targets at this point.
3. Under **Review role assignment**, choose the **Subject** and **Role**. Compare the displayed identifiers with the intended change, then select **Assign role**. In the walkthrough the administrator received a successful mutation and an independent subject inventory read confirmed that the subject now held the role ID.

[![Role assignment form for the disposable documentation reader and the docs-direct-search role.](assets/screenshots/console-local-role-assignment-desktop.png)](assets/screenshots/console-local-role-assignment-desktop.png)

*Figure 1. Role review controls after the successful assignment. This 1128 × 188 crop preserves the assignment controls from the original 1440 × 900 Chromium desktop capture.*

The same console page offers **Replace reviewed permissions** for an existing role. That action replaces the complete permission set and affects the role shared by all assigned subjects. The procedure above creates a dedicated role, so replacement is unnecessary.

## Verify the grant from a fresh session

Sign in again as the ordinary account using a fresh browser session. **Handbook A** should be available in **Index**. Search for `handbook` and confirm one visible hit in this fixture. **Handbook B** stayed out of this account's target list and the corresponding direct request returned HTTP `404`. The two indexes were both open and populated. The effective difference came from the index-local grants established in the fixture.

[![Ordinary browser session showing Handbook A selected and one result for the synthetic handbook query.](assets/screenshots/search-local-role-authorized-desktop.png)](assets/screenshots/search-local-role-authorized-desktop.png)

*Figure 2. A direct search under the newly authorized test subject. This 1440 × 364 crop of the 1440 × 900 Chromium desktop capture retains the selector and the result.*

## Revoke the assignment and clean up

1. Return to **Review role assignment**, select the same subject and role, and choose **Revoke role**. Verify the subject inventory no longer contains that role assignment.
2. Sign in with a fresh ordinary session. In the walkthrough **Index** had no available targets, and direct search of Handbook A returned HTTP `404`. The fixture's index ACLs were still configured. For an incident that requires ending already established browser sessions, use the separate [session invalidation procedure](browser-session-administration.md).
3. If this disposable role is no longer needed, locate it in the role inventory. After removing its enabled subject assignments, select **Confirm selected role**, then **Disable**. Check the stored role's **disabled** state. Dependencies such as enabled document-server grants or enrollment defaults can also block disablement. See the [role mutation reference](../search-server/identity-administration-api.md#roles-and-the-permission-catalog).

| Observed operation | Independent verification |
| --- | --- |
| Create the role | HTTP `201`, enabled with `INDEX_SEARCH_DIRECT`, no role on the ordinary subject yet |
| Assign the role | HTTP `200`, one affected record, role present in subject inventory |
| Search after a fresh sign-in | Handbook A offered and one hit returned, Handbook B absent from the selector and direct request returned HTTP `404` |
| Revoke the role | HTTP `200`, one affected record, assignment absent on independent readback |
| Search after a fresh sign-in following revocation | No physical search targets, direct request to Handbook A returned HTTP `404` |
| Disable the test role | HTTP `200`, one affected record, role marked disabled |

This exercise used the production Angular build, Chromium, and an isolated Search Server configured for local password and TOTP sign-in. Independent inventory reads corroborated the administrative operations. The test verified the audit chain and checked the stored audit of the disposable server for successful create, assign, revoke, and disable actions. At a 390-pixel viewport, the roles page fit without horizontal page scrolling. In an operating deployment, a closed response alone does not identify which authority check rejected a request.
