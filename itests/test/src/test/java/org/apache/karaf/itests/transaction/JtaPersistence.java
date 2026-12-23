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

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;

import javax.sql.DataSource;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.transaction.TransactionManager;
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

    JtaPersistence(Object transactionManager, JtaDataSources jtaDataSources, Object service, String name) throws Exception {
        DataSourceFactory dataSourceFactory = (DataSourceFactory) service;
        this.transactionManager = (TransactionManager) transactionManager;
        dataSource = dataSourceFactory.createDataSource(TwoDatabases.url(name));
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("create table BOOKING (id bigint primary key, flight varchar(255))");
        }
        factory = BookingPersistence.createFactory("org.apache.openjpa.persistence.PersistenceProviderImpl",
                jtaDataSources.create(name, dataSource, dataSourceFactory.createXADataSource(TwoDatabases.url(name))), dataSource,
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

}
