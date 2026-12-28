package com.apargo.services.storage.application.port.in;

import com.apargo.services.storage.application.port.in.command.TeardownTenantCommand;

/**
 * Tenant offboarding. Separate from {@code DeleteMediaUseCase} because it is asynchronous, unbounded in
 * size, needs its own scope, and is started by the organisation service rather than by a tenant.
 */
public interface TeardownTenantUseCase {

    /**
     * Accepts the request and returns immediately. An org teardown can span
     * millions of objects and cannot run inside a request.
     *
     * @return a handle for correlating the work in logs and the audit trail
     */
    String requestTeardown(TeardownTenantCommand command);
}
