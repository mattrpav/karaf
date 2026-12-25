/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.karaf.services.transaction.atomikos.internal;

import java.util.Collection;

import com.atomikos.datasource.RecoverableResource;
import com.atomikos.icatch.RecoveryService;
import com.atomikos.recovery.PendingTransactionRecord;

/**
 * Keeps the unfinished commits in the transaction log.
 *
 * Atomikos deletes them once all the registered resources are recovered. In OSGi a resource can be registered later,
 * or be removed before the transaction manager stops, and its part of the transaction would be rolled back.
 * Atomikos still deletes them after com.atomikos.icatch.forget_orphaned_log_entries_delay.
 */
class UnfinishedCommits implements RecoverableResource {

    private volatile boolean pending;
    private volatile boolean closed;

    @Override
    public boolean recover(long startOfRecoveryScan, Collection<PendingTransactionRecord> expiredCommittingCoordinators,
                           Collection<PendingTransactionRecord> indoubtForeignCoordinatorsToKeep) {
        pending = !expiredCommittingCoordinators.isEmpty();
        return !pending;
    }

    @Override
    public boolean hasPendingParticipantsFromLastRecoveryScan() {
        return pending;
    }

    @Override
    public void setRecoveryService(RecoveryService recoveryService) {
        // nothing to recover
    }

    @Override
    public String getName() {
        return "karaf-unfinished-commits";
    }

    @Override
    public boolean isSameRM(RecoverableResource resource) {
        return resource == this;
    }

    @Override
    public void close() {
        closed = true;
    }

    @Override
    public boolean isClosed() {
        return closed;
    }

    /**
     * Atomikos keeps the resources in a hash set, and skips the ones after a resource which isn't recovered.
     * The hash code of its own resources is 0, so this one is the last.
     */
    @Override
    public int hashCode() {
        return 0xFFFF;
    }

    @Override
    public boolean equals(Object other) {
        return other == this;
    }

}
