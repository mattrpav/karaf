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

import javax.sql.DataSource;

import jakarta.transaction.TransactionManager;
import org.apache.karaf.itests.jms.Broker;
import org.osgi.service.jdbc.DataSourceFactory;

/**
 * Sends or receives a message, and inserts a row, in one transaction.
 */
class JmsAndDatabase {

    private final TransactionManager transactionManager;
    private final Object connectionFactory;
    private final DataSource dataSource;
    private final DataSource jtaDataSource;

    JmsAndDatabase(Object transactionManager, JtaDataSources factory, Object service, Object connectionFactory) throws Exception {
        DataSourceFactory dataSourceFactory = (DataSourceFactory) service;
        this.transactionManager = (TransactionManager) transactionManager;
        this.connectionFactory = connectionFactory;
        String name = "jms" + System.nanoTime();
        dataSource = dataSourceFactory.createDataSource(TwoDatabases.url(name));
        jtaDataSource = factory.create(name, dataSource, dataSourceFactory.createXADataSource(TwoDatabases.url(name)));
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("create table item (id identity)");
        }
    }

    void send(String text, boolean commit) throws Exception {
        transactionManager.begin();
        try {
            Broker.send(connectionFactory, text);
            Broker.send(connectionFactory, text);
            insert();
        } finally {
            complete(commit);
        }
    }

    String receive(boolean commit) throws Exception {
        transactionManager.begin();
        try {
            insert();
            return Broker.receive(connectionFactory);
        } finally {
            complete(commit);
        }
    }

    private void insert() throws SQLException {
        try (Connection connection = jtaDataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("insert into item default values");
        }
    }

    private void complete(boolean commit) throws Exception {
        if (commit) {
            transactionManager.commit();
        } else {
            transactionManager.rollback();
        }
    }

    int count() throws SQLException {
        return TwoDatabases.count(dataSource, "item");
    }

}
