# Search in the browser

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--user">User guide</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-account-search-outline:</span> Search users</span>
</div>

## Recognize the page and your session

Open the gateway URL supplied by your operator. The top bar shows the project mark, language selector, and current session. In the illustrated local smoke the session is **Anonymous**; the index list therefore says **Index list unavailable** and the Search button is disabled. This is expected under the backend's required-authentication profile, not a missing index. The frontend does not show the raw credentials or source-store token.

[![Desktop browser search page with an Anonymous session, empty query, unavailable index list, and disabled Search button.](assets/screenshots/search-anonymous-desktop.png)](assets/screenshots/search-anonymous-desktop.png)

*Figure 1 — Real 1440 × 1000 desktop capture, published as a 1440 × 690 pixel PNG cropped below the footer without resampling or reconstructing the retained pixels. The capture uses the isolated document-server Compose profile with an anonymous session. No document text or secret is visible.*

Choose **English** or **Čeština** in the top bar. The selection changes UI labels. It does not change the analyzer used to index documents, grant access, or translate indexed content. The browser may keep a non-secret language preference locally; session and authorization stay with the backend.

## Sign in

Select **Sign in** when the deployment offers local authentication. The local form has **Username**, **Password**, and **TOTP code** fields. Use the current code from your authenticator. External buttons are enabled only when the corresponding provider has been configured by the deployer. In the illustrated local smoke, Microsoft Entra ID, Google, Generic OIDC, and SAML 2.0 are visibly marked **Not configured**; do not assume they are universally unavailable.

[![Desktop sign-in panel with provider buttons marked Not configured and blank username, password, and TOTP fields.](assets/screenshots/sign-in-desktop.png)](assets/screenshots/sign-in-desktop.png)

*Figure 2 — Real desktop capture, 1440 × 1000, same isolated current-checkout compose build, local sign-in panel opened without entering credentials. This shows a form state, not proof of successful authentication.*

If the login fails, check the username, password, and current TOTP code and use **Recover account access** only if the operator has enabled that workflow. Contact an administrator for a locked, expired, or unprovisioned account. Do not send passwords, TOTP seeds, recovery material, or bearer tokens in support tickets. After a successful login, the session label changes and the client refreshes available index and capability information. A visible index is only an affordance; the backend still decides each search request.

If a request that needs sign-in is rejected, check the session indicator after refreshing the page. A local session that has expired or been ended by an administrator can return the browser to **Anonymous**. Use **Sign in** again if you still expect access. If the problem recurs, report the time and any safe request reference to your operator. Administrators can check the [browser session inventory and audit](browser-session-administration.md).

## Run a search

1. Enter a query in **Search query**. Start with a simple term known to be present in the selected index. Query syntax and interpretation depend on the backend's parser and index analyzer; see [query execution](../kernel/query-and-lifecycle.md) for the library concepts.
2. Select an index offered by the **Index** control. Its presence does not imply access to every document in another service or source store.
3. Open **Basic parameters** or **Bounded result window** only when you need to adjust the request. Keep result windows within the configured server limits; do not treat large windows as bulk export.
4. Select **Search**. The result list shows safe metadata the backend returned. If a rich card is `MATERIALIZED`, it can include a title, description, snippet, or display URL. `NO_PROJECTION` and `UNAVAILABLE` mean those fields are absent or unavailable at that boundary; the client must not reconstruct them from a source key or raw source data.

[![Signed-in desktop search showing query rendered, the documentation demo index, ten hits on the first page, and fallback result metadata.](assets/screenshots/search-authenticated-results-desktop.png)](assets/screenshots/search-authenticated-results-desktop.png)

*Figure 3 — Real 1440 × 857 desktop image from the same isolated build after local password and TOTP sign-in. The query `rendered` returned 12 visible hits, with hits 1–10 in the first window. The browser displayed fallback result metadata for this session; the screenshot does not establish why rich fields were unavailable.*

The separate document-server smoke helper stored/indexed 133 synthetic documentation sources and verified 10 `MATERIALIZED` cards through its authorized HTTP path. The browser session above received fallback representations. Different credentials and routes can expose different materialization outcomes; neither screenshot nor helper count is a general guarantee of rich fields or disclosure rights.

## Interpret empty, denied, and error states

An unavailable index list can mean the session is signed out, the account has no authorized open index, or the backend is unreachable. Check the session indicator first. If you are signed in and an expected index is unavailable, ask the operator to check your access and the index state. The server may also return `404` for an inaccessible index. See the [backend security rules](../search-server/security-model.md).

### Search completed with no results

The result panel says **No results were returned for this bounded result window** and shows the offset. If the offset is greater than zero, return to the first window. If that window is empty, confirm the index selection and try a simpler term you expect to find in that index. The outcome describes the hits visible to your session in the requested window. Content in another index or outside your access may still match.

[![Signed-in desktop search for missingmarker in Console witness, with the no-results message and offset 0.](assets/screenshots/search-empty-results-desktop.png)](assets/screenshots/search-empty-results-desktop.png)

*Figure 4 — Successful search with zero hits at offset 0. Cropped from a 1440 × 900 Chromium desktop capture to 1440 × 292.*

### The search request failed

The result panel shows **Not available** and a **Request failed** message. In the example below, typing a lone `(` produced status `422` and error code `QUERY_INVALID`. Complete or remove unmatched parentheses, then select **Search** again. If the syntax is valid but still rejected, check the query forms supported by the selected index or ask its operator. When escalating a persistent failure, share the status, error code and request ID shown in the panel. Keep credentials and sensitive query terms out of support tickets.

[![Signed-in desktop search for a lone opening parenthesis, showing Request failed, status 422, QUERY_INVALID, and a request ID.](assets/screenshots/search-invalid-query-desktop.png)](assets/screenshots/search-invalid-query-desktop.png)

*Figure 5 — Rejected query with the diagnostic fields rendered by the browser. Cropped from a 1440 × 900 Chromium desktop capture to 1440 × 480.*

Figures 4 and 5 come from the production Angular build served alongside a fresh standalone Search Server on the same origin. An ordinary signed-in account searched a synthetic index containing one document. The observed sequence was `witnessmarker` (HTTP 200, one hit), `missingmarker` (HTTP 200, zero hits), `(` (HTTP 422, no previous hits displayed), and `witnessmarker` again (HTTP 200, one hit).

### Use the search form with a keyboard

1. Type your query in **Search query**. Press **Tab** to move to **Index**, then use the selector's keyboard controls to choose a target.
2. Press **Tab** to reach **Search**, then **Enter** to submit. Focus stays on **Search** while the request runs and after the response. Pressing **Enter** again while the request is pending leaves the original request in progress.
3. Use **Shift+Tab** twice from **Search** to return to the query field. To review a response with assistive technology, navigate to the **Search results** heading.

The browser exposes a polite status update while searching, when a result window arrives, and when that window is empty. The result heading and error panel remain available for review. In the Chromium walkthrough, keyboard submission returned one result, an empty window, a rejected query, and one result after correction. The focus stayed on **Search** for each response. The empty-window case also passed at a width of 390 pixels without horizontal scrolling. The check inspected Chromium's accessibility tree. See [browser deployment verification](deployment-verification.md) for checks with assistive technology on the deployment's supported browsers.

### Move between result pages

When more results are available, use **Tab** to reach the page controls below the results. Press **Enter** on a page number, **Next**, or **Previous**. Focus moves to the **Search results** heading and stays there while the selected window loads. The page navigation identifies the current page. Tab from the heading to continue through available result links and page controls.

The standalone Chromium walkthrough used a query with 11 matches. It moved from results 1–10 to result 11 with the **2** button, returned with **Previous**, moved forward with **Next**, and returned with **1**. Each action sent one request and kept focus on the heading through the response. A named search group can expose a page window without disclosing the total count.

## Search a named group

The **Index** selector may offer a named search group, also called a metaindex. Choose its display name and submit your query in the same way as for a single index. The server searches the physical members your current session can use. The group response shows a bounded window without a total hit count or a list of member indexes. **Showing 1–1** means the current page shows one hit. Other eligible hits may appear on a later page.

In the illustrated standalone run, the ordinary test account selected **Operations handbooks** and searched for `handbook`. It received one hit and saw only the group's name in the selector. The screenshot shows the fallback label for the ranked hit in this fixture.

[![Desktop search for handbook using Operations handbooks, with one ranked result and no total hit count.](assets/screenshots/search-metaindex-group-desktop.png)](assets/screenshots/search-metaindex-group-desktop.png)

*Figure 6. A group search under an ordinary authenticated account. The 1440 × 364 crop of a 1440 × 900 Chromium desktop capture retains the selected group and the first result.*

If a page reports a stale search window, select **Search again from the first page**. If a previously offered group is missing, refresh the page and check your sign-in state. The group can disappear when its definition changes or when no member is currently available to your session. Ask the operator to check the group if you still expect access. The [administrator walkthrough](metaindex-administration.md) describes the executed fixture.

**Evidence trail** · Real gateway screenshots and standalone search responses, the `search-home` component and tests, the session and capability API, and the document-server demo smoke run.
