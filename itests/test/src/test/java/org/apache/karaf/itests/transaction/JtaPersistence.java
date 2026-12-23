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
import java.sql.Statement;
import java.util.Map;

import javax.sql.DataSource;
import javax.sql.XAConnection;
import javax.sql.XADataSource;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import jakarta.transaction.TransactionManager;
import org.apache.geronimo.transaction.manager.WrapperNamedXAResource;
import org.apache.karaf.itests.persistence.Booking;
import org.apache.karaf.itests.persistence.BookingPersistence;
import org.osgi.service.jdbc.DataSourceFactory;

/**
 * Stores entities with OpenJPA in JTA transactions. OpenJPA finds the transaction manager in the service registry.
 */
class JtaPersistence {

    private final TransactionManager transactionManager;
    private final DataSource dataSource;
    private final EntityManagerFactory factory;

    JtaPersistence(Object transactionManager, Object service, String name) throws Exception {
        DataSourceFactory dataSourceFactory = (DataSourceFactory) service;
        this.transactionManager = (TransactionManager) transactionManager;
        dataSource = dataSourceFactory.createDataSource(TwoDatabases.url(name));
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("create table BOOKING (id bigint primary key, flight varchar(255))");
        }
        factory = BookingPersistence.createFactory("org.apache.openjpa.persistence.PersistenceProviderImpl",
                enlisting(dataSourceFactory.createXADataSource(TwoDatabases.url(name))), dataSource,
                Map.of("openjpa.RuntimeUnenhancedClasses", "supported", "openjpa.DynamicEnhancementAgent", "false",
                        "openjpa.ManagedRuntime", "org.apache.openjpa.ee.OSGiManagedRuntime"));
    }

    void store(long id, boolean commit) throws Exception {
        transactionManager.begin();
        try (EntityManager em = factory.createEntityManager()) {
            em.persist(new Booking(id, "AF3030"));
            em.flush();
        } finally {
            if (commit) {
                transactionManager.commit();
            } else {
                transactionManager.rollback();
            }
        }
    }

    boolean exists(long id) {
        try (EntityManager em = factory.createEntityManager()) {
            return em.find(Booking.class, id) != null;
        }
    }

    int count() throws SQLException {
        return TwoDatabases.count(dataSource, "BOOKING");
    }

    void close() {
        factory.close();
    }

    /**
     * A data source which enlists its connections in the current transaction.
     */
    private DataSource enlisting(XADataSource xaDataSource) {
        return (DataSource) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {DataSource.class}, (proxy, method, args) -> {
            if (method.getName().equals("getConnection")) {
                return transactionManager.getStatus() == Status.STATUS_ACTIVE ? enlist(xaDataSource.getXAConnection()) : dataSource.getConnection();
            }
            return method.invoke(dataSource, args);
        });
    }

    private Connection enlist(XAConnection xaConnection) throws Exception {
        transactionManager.getTransaction().enlistResource(new WrapperNamedXAResource(xaConnection.getXAResource(), "booking"));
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
