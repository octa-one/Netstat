package aam.netstat.internal.interceptor

import aam.netstat.api.NetstatRequest

/**
 * Carries an already-captured [NetstatRequest] from [NetstatErrorInterceptor] (application layer)
 * to [NetstatInterceptor] (network layer) so the body isn't read — and written to disk — twice.
 */
internal class NetstatCapturedRequest(val request: NetstatRequest)
