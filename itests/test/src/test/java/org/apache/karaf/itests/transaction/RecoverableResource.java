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
package org.apache.karaf.itests.transaction;

import java.util.ArrayList;
import java.util.List;

import javax.transaction.xa.XAException;
import javax.transaction.xa.XAResource;
import javax.transaction.xa.Xid;

import jakarta.transaction.TransactionManager;
import org.apache.geronimo.transaction.manager.NamedXAResource;
import org.apache.geronimo.transaction.manager.NamedXAResourceFactory;
import org.apache.geronimo.transaction.manager.RecoverableTransactionManager;

/**
 * Keeps prepared transactions until they are committed. Commit fails while it is not available.
 */
class RecoverableResource implements NamedXAResource {

    private final String name;
    private final List<Xid> prepared = new ArrayList<>();
    private boolean available = true;
    private int committed;

    RecoverableResource(String name) {
        this.name = name;
    }

    static void commit(Object service, RecoverableResource... resources) throws Exception {
        TransactionManager transactionManager = (TransactionManager) service;
        transactionManager.begin();
        for (RecoverableResource resource : resources) {
            transactionManager.getTransaction().enlistResource(resource);
        }
        transactionManager.commit();
    }

    static void recover(Object service, RecoverableResource resource) {
        ((RecoverableTransactionManager) service).registerNamedXAResourceFactory(new NamedXAResourceFactory() {
            @Override
            public String getName() {
                return resource.getName();
            }

            @Override
            public NamedXAResource getNamedXAResource() {
                return resource;
            }

            @Override
            public void returnNamedXAResource(NamedXAResource namedXAResource) {
            }
        });
    }

    synchronized void setUnavailable() {
        available = false;
    }

    /**
     * An available resource with the same prepared transactions.
     */
    synchronized RecoverableResource reopen() {
        RecoverableResource resource = new RecoverableResource(name);
        resource.prepared.addAll(prepared);
        return resource;
    }

    synchronized int getCommitted() {
        return committed;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public synchronized int prepare(Xid xid) {
        prepared.add(xid);
        return XA_OK;
    }

    @Override
    public synchronized void commit(Xid xid, boolean onePhase) throws XAException {
        if (!available) {
            throw new XAException(XAException.XAER_RMFAIL);
        }
        if (!prepared.remove(xid)) {
            throw new XAException(XAException.XAER_NOTA);
        }
        committed++;
    }

    @Override
    public synchronized void rollback(Xid xid) {
        prepared.remove(xid);
    }

    @Override
    public synchronized Xid[] recover(int flag) {
        return prepared.toArray(new Xid[0]);
    }

    @Override
    public void start(Xid xid, int flags) {
    }

    @Override
    public void end(Xid xid, int flags) {
    }

    @Override
    public void forget(Xid xid) {
    }

    @Override
    public boolean isSameRM(XAResource resource) {
        return resource == this;
    }

    @Override
    public int getTransactionTimeout() {
        return 0;
    }

    @Override
    public boolean setTransactionTimeout(int seconds) {
        return false;
    }

}
