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

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;

import javax.sql.DataSource;
import javax.sql.XAConnection;
import javax.sql.XADataSource;

import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionManager;
import org.apache.geronimo.transaction.manager.NamedXAResource;
import org.apache.geronimo.transaction.manager.NamedXAResourceFactory;
import org.apache.geronimo.transaction.manager.RecoverableTransactionManager;
import org.apache.geronimo.transaction.manager.WrapperNamedXAResource;
import org.apache.karaf.itests.jms.Broker;

/**
 * Enlists resources with the Geronimo transaction manager, which needs named resources.
 */
class GeronimoTransactions implements JtaDataSources {

    private final TransactionManager transactionManager;

    GeronimoTransactions(Object transactionManager) {
        this.transactionManager = (TransactionManager) transactionManager;
    }

    void commit(RecoverableResource... resources) throws Exception {
        transactionManager.begin();
        for (RecoverableResource resource : resources) {
            transactionManager.getTransaction().enlistResource(new WrapperNamedXAResource(resource, resource.getName()));
        }
        transactionManager.commit();
    }

    /**
     * Sends a message in a transaction which can't be completed.
     */
    void send(Object connectionFactory, String text, RecoverableResource resource) throws Exception {
        transactionManager.begin();
        Broker.send(connectionFactory, text);
        transactionManager.getTransaction().enlistResource(new WrapperNamedXAResource(resource, resource.getName()));
        try {
            transactionManager.commit();
        } catch (Exception e) {
            // the broker is not available
        }
    }

    void recover(RecoverableResource resource) {
        ((RecoverableTransactionManager) transactionManager).registerNamedXAResourceFactory(new NamedXAResourceFactory() {
            @Override
            public String getName() {
                return resource.getName();
            }

            @Override
            public NamedXAResource getNamedXAResource() {
                return new WrapperNamedXAResource(resource, resource.getName());
            }

            @Override
            public void returnNamedXAResource(NamedXAResource namedXAResource) {
            }
        });
    }

    @Override
    public DataSource create(String name, DataSource dataSource, XADataSource xaDataSource) {
        return (DataSource) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {DataSource.class}, (proxy, method, args) -> {
            if (method.getName().equals("getConnection")) {
                return transactionManager.getStatus() == Status.STATUS_ACTIVE ? enlist(name, xaDataSource.getXAConnection()) : dataSource.getConnection();
            }
            return method.invoke(dataSource, args);
        });
    }

    private Connection enlist(String name, XAConnection xaConnection) throws Exception {
        transactionManager.getTransaction().enlistResource(new WrapperNamedXAResource(xaConnection.getXAResource(), name));
        transactionManager.getTransaction().registerSynchronization(new Synchronization() {
            @Override
            public void beforeCompletion() {
            }

            @Override
            public void afterCompletion(int status) {
                try {
                    xaConnection.close();
                } catch (SQLException e) {
                    throw new IllegalStateException(e);
                }
            }
        });
        Connection connection = xaConnection.getConnection();
        return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Connection.class}, (proxy, method, args) -> {
            if (method.getName().equals("close")) {
                // closed once the transaction is completed
                return null;
            }
            try {
                return method.invoke(connection, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        });
    }

}
