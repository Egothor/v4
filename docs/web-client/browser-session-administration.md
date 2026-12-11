# Inspect and invalidate browser sessions

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--admin">Administration</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

## Choose the scope

| Intended action | Console control | Scope |
| --- | --- | --- |
| End one known browser session | **Invalidate** on its row, or **Review session invalidation** with the corresponding **Session id** | One opaque session handle, if it is still active |
| End every current browser session for an account | **Review subject invalidation** with the corresponding **Subject id** | Sessions held for that subject in this server's browser-session store at the time of the operation |

Both operations invalidate application sessions. A later permitted sign-in can establish a new session. For an account that must be disabled, use the separate [subject administration procedure](../search-server/identity-administration-api.md#subjects). External provider and proxy sessions have their own lifecycle. See [browser authentication boundaries](architecture.md).

## Identify the target in the inventory

1. In the console, open **Security administration → Browser sessions**. The server requires `SERVER_ADMIN` for this inventory and both invalidation operations. In the walkthrough, an ordinary signed-in subject received HTTP `403` on the inventory route.
2. Set **Inventory limit** from 1 to 100 and select **Refresh** if you need to reload the list. The console starts at 50. Absence from the bounded list alone does not establish that a specific session has ended.
3. Check **Subject**, **Method**, **Provider**, and **Expiry**. Expand **Details** to see the issue time and state. When the subject has multiple sessions, use the available incident information and issue time to identify the intended session. If the inventory cannot distinguish the target, leave the individual operation unconfirmed. The console's **Session** handle is an administrative identifier. The console exposes no cookie value or token digest.

## Invalidate one session

1. Select **Invalidate** on the identified row.
2. Focus moves to **Review session invalidation**. Verify the displayed handle. Press **Tab** to reach **Back**, or press **Escape** from the review to cancel. Both cancel without sending a mutation. Focus returns to the control that opened the review, or to the **Browser sessions** heading if that control is gone.
3. From the review heading, press **Tab** twice to reach **Confirm invalidation**, then press **Enter** to submit. Focus returns to the **Browser sessions** heading while the request runs. Wait for the result and automatic inventory refresh before starting another operation. Look for `BROWSER_SESSION_INVALIDATED` and **Affected 1**. If the operation reports that the session is unavailable, refresh before taking further action. A session can expire or end between inventory and confirmation.

[![Browser sessions console reviewing a single test session handle, with Back and Confirm invalidation controls.](assets/screenshots/console-browser-session-review-desktop.png)](assets/screenshots/console-browser-session-review-desktop.png)

*Figure 1. Review of a single local test session. The 1128 × 480 detail is cropped from a 1440 × 900 Chromium desktop capture.*

## Invalidate all current sessions for a subject

1. In **Session controls**, select the intended account under **Subject id**, then choose **Review subject invalidation**.
2. Verify that the review states that **all active browser sessions** for that subject will be invalidated. Use **Back** or **Escape** to return to **Review subject invalidation**, or choose **Confirm invalidation** to submit.
3. Record the affected count and compare it with the refreshed inventory. The count reflects matching stored session records removed at operation time. New sign-ins or concurrent expiry can change a later inventory. Verify the decision through an authorized [audit read](../search-server/audit-events-api.md). If an incident calls for correlation, use the available request or correlation reference, actor and operation time.

[![Browser sessions console reporting BROWSER_SESSION_INVALIDATED with two affected sessions and only the administrator session remaining in the inventory.](assets/screenshots/console-browser-session-invalidation-desktop.png)](assets/screenshots/console-browser-session-invalidation-desktop.png)

*Figure 2. Result of invalidating the two remaining sessions of the test subject. The 1128 × 495 detail is cropped from a 1440 × 900 Chromium desktop capture.*

## Verify the change from the affected browser

The walkthrough used the production Angular build and an isolated standalone Search Server. An ordinary local account signed in with password and TOTP in three independent Chromium contexts. The administrator signed in separately. The test read server-side inventory through an independent authorized credential and sent `GET /v1/search-targets` from each ordinary context to verify whether it remained authenticated.

The keyboard check verified focus on the review title when opening a row action and a subject action, and return to the initiating control on **Escape** or **Back**. Cancellation sent no mutation. After keyboard confirmation, the focus remained on **Browser sessions** as the affected inventory row disappeared.

| Step | Inventory for the ordinary subject | Authenticated search-target requests |
| --- | --- | --- |
| Before invalidation | Three sessions | HTTP `200` in all three contexts |
| Invalidate a single session | Two sessions remain | HTTP `401` in the selected context, HTTP `200` in both other contexts |
| Invalidate the subject's sessions | No remaining sessions | HTTP `401` in all three contexts |

The administrator's session continued to return HTTP `200`. The two mutation responses returned HTTP `200` with affected counts of one and two. The authorized audit read verified a valid chain and two administrator outcomes with reason `BROWSER_SESSION_INVALIDATED`. The invalidated local sessions also had `LOCAL_SESSION_INVALIDATED` records. Reloading an affected local browser returned it to **Anonymous**. This exercise covered local application sessions on one server.
