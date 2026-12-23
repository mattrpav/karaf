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
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

import javax.sql.DataSource;
import javax.sql.XAConnection;
import javax.sql.XADataSource;

import jakarta.transaction.TransactionManager;
import org.apache.geronimo.transaction.manager.WrapperNamedXAResource;
import org.osgi.service.jdbc.DataSourceFactory;

/**
 * Inserts a row in two databases in one transaction.
 */
class TwoDatabases {

    private final TransactionManager transactionManager;
    private final XADataSource[] xaDataSources = new XADataSource[2];
    private final DataSource[] dataSources = new DataSource[2];

    TwoDatabases(Object transactionManager, Object dataSourceFactory, String name) throws SQLException {
        DataSourceFactory factory = (DataSourceFactory) dataSourceFactory;
        this.transactionManager = (TransactionManager) transactionManager;
        for (int i = 0; i < 2; i++) {
            xaDataSources[i] = factory.createXADataSource(url(name + i));
            dataSources[i] = factory.createDataSource(url(name + i));
            try (Connection connection = dataSources[i].getConnection(); Statement statement = connection.createStatement()) {
                statement.execute("create table item (id identity)");
            }
        }
    }

    void insert(boolean commit) throws Exception {
        XAConnection[] connections = new XAConnection[2];
        transactionManager.begin();
        try {
            for (int i = 0; i < 2; i++) {
                connections[i] = xaDataSources[i].getXAConnection();
                transactionManager.getTransaction().enlistResource(
                        new WrapperNamedXAResource(connections[i].getXAResource(), "database" + i));
                try (Statement statement = connections[i].getConnection().createStatement()) {
                    statement.executeUpdate("insert into item default values");
                }
            }
        } finally {
            if (commit) {
                transactionManager.commit();
            } else {
                transactionManager.rollback();
            }
            for (XAConnection connection : connections) {
                if (connection != null) {
                    connection.close();
                }
            }
        }
    }

    int countFirst() throws SQLException {
        return count(dataSources[0], "item");
    }

    int countSecond() throws SQLException {
        return count(dataSources[1], "item");
    }

    static Properties url(String database) {
        Properties properties = new Properties();
        properties.setProperty(DataSourceFactory.JDBC_URL, "jdbc:h2:mem:" + database + ";DB_CLOSE_DELAY=-1");
        return properties;
    }

    static int count(DataSource dataSource, String table) throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery("select count(*) from " + table)) {
            result.next();
            return result.getInt(1);
        }
    }

}
