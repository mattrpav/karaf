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
import java.util.function.UnaryOperator;

import javax.sql.DataSource;
import javax.sql.XAConnection;
import javax.sql.XADataSource;

import com.atomikos.jdbc.AtomikosDataSourceBean;
import jakarta.transaction.TransactionManager;
import org.apache.karaf.itests.jms.Broker;
import org.osgi.service.jdbc.DataSourceFactory;

/**
 * Enlists resources with the Atomikos transaction manager, which needs its own data source.
 */
class AtomikosTransactions implements JtaDataSources {

    private final TransactionManager transactionManager;

    AtomikosTransactions(Object transactionManager) {
        this.transactionManager = (TransactionManager) transactionManager;
    }

    @Override
    public DataSource create(String name, DataSource dataSource, XADataSource xaDataSource) throws Exception {
        AtomikosDataSourceBean bean = new AtomikosDataSourceBean();
        bean.setUniqueResourceName(name);
        bean.setXaDataSource(xaDataSource);
        bean.setMaxPoolSize(5);
        bean.init();
        return bean;
    }

    void commit(DataSource... dataSources) throws Exception {
        transactionManager.begin();
        for (DataSource dataSource : dataSources) {
            try (Connection connection = dataSource.getConnection()) {
                // a statement enlists the resource
                connection.createStatement().close();
            }
        }
        transactionManager.commit();
    }

    /**
     * Sends a message in a transaction which can't be completed.
     */
    void send(Object connectionFactory, String text, DataSource dataSource) throws Exception {
        transactionManager.begin();
        Broker.send(connectionFactory, text);
        try (Connection connection = dataSource.getConnection()) {
            // a statement enlists the resource
            connection.createStatement().close();
        }
        try {
            transactionManager.commit();
        } catch (Exception e) {
            // the broker is not available
        }
    }

    /**
     * A data source which uses the given XA resource.
     */
    DataSource create(RecoverableResource resource, Object service) throws Exception {
        XADataSource xaDataSource = ((DataSourceFactory) service).createXADataSource(TwoDatabases.url(resource.getName()));
        return create(resource.getName(), null, proxy(XADataSource.class, xaDataSource, "getXAConnection",
                connection -> proxy(XAConnection.class, (XAConnection) connection, "getXAResource", original -> resource)));
    }

    static void close(DataSource dataSource) {
        ((AtomikosDataSourceBean) dataSource).close();
    }

    private static <T> T proxy(Class<T> type, T target, String name, UnaryOperator<Object> result) {
        return type.cast(Proxy.newProxyInstance(AtomikosTransactions.class.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            try {
                Object value = method.invoke(target, args);
                return method.getName().equals(name) ? result.apply(value) : value;
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }));
    }

}
