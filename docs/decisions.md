# Decisions

Choices that were weighed and could be reopened: what was decided, why, and what would change it.
One entry each, newest first. How the code works now is in `CLAUDE.md`.

## Cookies of a mocked answer are not saved

2026-12-30 · Decided, may be reopened

**Context.** OkHttp saves cookies below the application interceptors, and `NetstatMockInterceptor` is one
of them. A `Set-Cookie` in a mocked answer therefore reaches the app in the response, but not its
`CookieJar`, and later requests do not send it.

**Decision.** Leave it so. A mock changes the answer to one call and nothing else.

**Why.**
- The real server does not know a made-up session, so sending its cookie would only bring a 401.
  Calls that are mocked as well do not need it: rules do not look at cookies.
- The cookie would go into the app's real jar. It could replace a real session, and stay there after
  the mock is turned off: a bug with no mock in sight.

**What it costs.** An app that reads its own jar, to tell whether the user is logged in for example,
does not see a mocked login. Nor is a mocked `Set-Cookie` sent on when its value is one the server
would accept.

**Reopen when** someone needs one of those two.

**How it could be done.** In `NetstatMockInterceptor`, before a mocked answer is returned: parse it with
`Cookie.parseAll(url, headers)` and, if there are any, pass them to `chain.cookieJar.saveFromResponse`.
`Interceptor.Chain.cookieJar` is there in OkHttp 5.5.0; older versions lack it, so a `LinkageError` has
to be caught (which version added it was not checked). Since it writes to the app's own data, consider
making it a choice per rule, off by default.
