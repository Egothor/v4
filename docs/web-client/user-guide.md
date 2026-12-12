# Search in the browser

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--user">User guide</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-account-search-outline:</span> Search users</span>
</div>

## Run a search

1. Open the search page supplied by your operator and [sign in](#sign-in) if your deployment requires it.
2. Select an index or search group in **Index**.
3. Enter a word you expect to find in **Search query**.
4. Select **Search**. Look for matching documents in **Search results**.

A matching document can appear with only a basic label. Some results also have a title, description, snippet, or link. See [Result has no preview](#result-has-no-preview) if you need more detail about a hit.

[![Signed-in desktop search showing query rendered, the documentation demo index, ten hits on the first page, and fallback result metadata.](assets/screenshots/search-authenticated-results-desktop.png)](assets/screenshots/search-authenticated-results-desktop.png)

*Figure 1. The first page of matches with basic result labels.*

??? note "Search controls and screenshot evidence"
    **Basic parameters** and **Bounded result window** adjust the request within server limits. Use the result window for paging. Interpretation of a query follows the backend's parser and index analyzer. See the [query lifecycle](../kernel/query-and-lifecycle.md).

    The 1440 × 857 desktop capture shows the isolated document-server Compose build after password and TOTP sign-in. The query `rendered` returned 12 visible hits with hits 1–10 in the first window. The browser displayed fallback result metadata. The capture leaves the cause of the missing rich fields undetermined.

## Recognize the page and your session

Check the session label in the top bar. With required sign-in, an **Anonymous** session shows **Index list unavailable** and disables **Search**.

[![Desktop browser search page with an Anonymous session, empty query, unavailable index list, and disabled Search button.](assets/screenshots/search-anonymous-desktop.png)](assets/screenshots/search-anonymous-desktop.png)

*Figure 2. Search page before sign-in.*

Choose **English** or **Čeština** to change the interface labels. Search still uses the selected index's analyzer and indexed content. The browser may remember your language preference.

??? note "Session and screenshot evidence"
    The isolated document-server Compose profile required authentication. The 1440 × 1000 desktop capture is published as a 1440 × 690 crop below the footer with the retained pixels unchanged. The frontend does not expose raw credentials or the source-store token. Session and authorization stay with the backend.

## Sign in

Select **Sign in** when the deployment offers local authentication. The local form has **Username**, **Password**, and **TOTP code** fields. Use the current code from your authenticator. External buttons are enabled only when the corresponding provider has been configured by the deployer. In the illustrated local smoke, Microsoft Entra ID, Google, Generic OIDC, and SAML 2.0 are visibly marked **Not configured**; do not assume they are universally unavailable.

[![Desktop sign-in panel with provider buttons marked Not configured and blank username, password, and TOTP fields.](assets/screenshots/sign-in-desktop.png)](assets/screenshots/sign-in-desktop.png)

*Figure 3. Local sign-in form and provider availability in the example deployment.*

??? note "Sign-in screenshot evidence"
    The 1440 × 1000 desktop capture shows the form opened without credentials entered in the same isolated Compose build. The separate results capture above shows the authenticated session.

If the login fails, check the username, password, and current TOTP code and use **Recover account access** only if the operator has enabled that workflow. Contact an administrator for a locked, expired, or unprovisioned account. Do not send passwords, TOTP seeds, recovery material, or bearer tokens in support tickets. After a successful login, the session label changes and the client refreshes available index and capability information. A visible index is only an affordance; the backend still decides each search request.

If a request that needs sign-in is rejected, check the session indicator after refreshing the page. A local session that has expired or been ended by an administrator can return the browser to **Anonymous**. Use **Sign in** again if you still expect access. If the problem recurs, report the time and any safe request reference to your operator. Administrators can check the [browser session inventory and audit](browser-session-administration.md).

## Interpret empty, denied, and error states

### Can't select an index

Check the session label first. If you are signed in and the index is still unavailable, ask your operator to check your access and whether the index is open and the service is reachable.

??? note "Index access diagnostics"
    The backend can return `404` for an inaccessible index. See the [backend security rules](../search-server/security-model.md).

### No results { #search-completed-with-no-results }

If the search completed and the page is empty, check the selected index and return to the first page before changing the query. If the first page is empty, try a simpler word. The search covers only the selected target and the content available to your session.

[![Signed-in desktop search for missingmarker in Console witness, with the no-results message and offset 0.](assets/screenshots/search-empty-results-desktop.png)](assets/screenshots/search-empty-results-desktop.png)

*Figure 4. Search completed with an empty first page.*

### Result has no preview

Search can find a document even when the preview is missing. The preview uses the details available to your session. Opening the original document is a separate action and may require separate access.

??? note "Result-card statuses and observed evidence"
    A `MATERIALIZED` card can show fields such as title, description, snippet, or display URL. `NO_PROJECTION` and `UNAVAILABLE` identify absent or unavailable fields. The client must use returned fields and must not reconstruct missing card fields from source keys or raw source data.

    The separate document-server smoke stored and indexed 133 synthetic documentation sources and verified 10 `MATERIALIZED` cards through its authorized HTTP path. The browser result in Figure 1 used fallback labels. The two observations apply to their own routes and credentials. See the [document-server smoke procedure](../search-server/deployment.md#run-the-isolated-functional-smoke).

### The search request failed

If the panel says **Request failed**, check the query for unmatched parentheses or try a simple word, then select **Search** again. If the failure recurs, share the status, error code and request ID with your operator. Keep credentials and sensitive query terms out of support tickets.

[![Signed-in desktop search for a lone opening parenthesis, showing Request failed, status 422, QUERY_INVALID, and a request ID.](assets/screenshots/search-invalid-query-desktop.png)](assets/screenshots/search-invalid-query-desktop.png)

*Figure 5. The error panel gives a request reference and diagnostic fields.*

??? note "Empty-window and query-error evidence"
    Figures 4 and 5 come from the production Angular build served alongside a fresh standalone Search Server on the same origin. Their 1440 × 292 and 1440 × 480 images are crops from 1440 × 900 Chromium captures. The empty-window panel reports **No results were returned for this bounded result window** and offset 0. The rejected lone `(` produced **Not available**, HTTP `422`, and `QUERY_INVALID`.

    An ordinary signed-in account searched a synthetic index containing one document. The observed sequence was `witnessmarker` (HTTP 200, one hit), `missingmarker` (HTTP 200, zero hits), `(` (HTTP 422, no previous hits displayed), and `witnessmarker` again (HTTP 200, one hit).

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
