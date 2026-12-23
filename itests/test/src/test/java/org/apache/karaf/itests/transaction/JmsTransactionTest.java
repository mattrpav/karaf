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

import java.util.Dictionary;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import org.apache.karaf.itests.jms.Broker;
import org.apache.karaf.itests.jms.JmsTestSupport;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.ops4j.pax.exam.junit.PaxExam;
import org.ops4j.pax.exam.spi.reactors.ExamReactorStrategy;
import org.ops4j.pax.exam.spi.reactors.PerMethod;
import org.osgi.framework.Bundle;
import org.osgi.service.cm.ConfigurationAdmin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

@RunWith(PaxExam.class)
@ExamReactorStrategy(PerMethod.class)
public class JmsTransactionTest extends JmsTestSupport {

    private static final String TRANSACTION_MANAGER = "jakarta.transaction.TransactionManager";

    @Test
    public void commitAndRollback() throws Exception {
        install("transaction");
        Object transactionManager = getOsgiService(TRANSACTION_MANAGER, null, 30000);
        commitAndRollback(transactionManager, new GeronimoTransactions(transactionManager));
    }

    @Test
    public void atomikosCommitAndRollback() throws Exception {
        install("transaction-manager-atomikos");
        Object transactionManager = getOsgiService(TRANSACTION_MANAGER, null, 30000);
        commitAndRollback(transactionManager, new AtomikosTransactions(transactionManager));
        assertNull(findBundleByName("org.apache.karaf.services.transaction.geronimo"));
    }

    private void commitAndRollback(Object transactionManager, JtaDataSources dataSources) throws Exception {
        Broker broker = new Broker(data());
        try {
            Object connectionFactory = connectionFactory();
            JmsAndDatabase transactions = new JmsAndDatabase(transactionManager, dataSources, h2(), connectionFactory);

            transactions.send("rollback", false);
            assertEquals(0, transactions.count());
            assertEquals(List.of(), Broker.messages());

            transactions.send("commit", true);
            assertEquals(1, transactions.count());
            assertEquals(List.of("commit", "commit"), Broker.messages());

            // without a transaction
            Broker.send(connectionFactory, "message");
            assertEquals("message", transactions.receive(false));
            assertEquals(1, transactions.count());
            assertEquals("message", transactions.receive(true));
            assertEquals(2, transactions.count());
            assertEquals(List.of(), Broker.messages());

            execute("jms:send test test command");
            assertContains("command", execute("jms:browse test test"));
        } finally {
            broker.stop();
        }
    }

    @Test
    public void recovery() throws Exception {
        install("transaction");
        Broker broker = new Broker(data());
        Object connectionFactory = connectionFactory();
        PreparedTransaction stop = new PreparedTransaction(broker);
        new GeronimoTransactions(getOsgiService(TRANSACTION_MANAGER, null, 30000)).send(connectionFactory, "recovered", stop);

        restart("org.apache.karaf.services.transaction.geronimo", () -> { });
        assertRecovered();
    }

    @Test
    public void atomikosRecovery() throws Exception {
        // short timeouts, the recovery starts once the transaction has expired
        Dictionary<String, Object> properties = new Hashtable<>();
        properties.put("com.atomikos.icatch.log_base_dir", System.getProperty("karaf.data") + "/atomikos");
        properties.put("com.atomikos.icatch.default_jta_timeout", "2000");
        properties.put("com.atomikos.icatch.max_timeout", "2000");
        properties.put("com.atomikos.icatch.recovery_delay", "1000");
        properties.put("com.atomikos.icatch.oltp_max_retries", "1");
        properties.put("com.atomikos.icatch.oltp_retry_interval", "500");
        getOsgiService(ConfigurationAdmin.class).getConfiguration("org.apache.karaf.transaction.atomikos", null).update(properties);
        install("transaction-manager-atomikos");
        Broker broker = new Broker(data());
        Object connectionFactory = connectionFactory();
        PreparedTransaction stop = new PreparedTransaction(broker);
        AtomikosTransactions transactions = new AtomikosTransactions(getOsgiService(TRANSACTION_MANAGER, null, 30000));
        DataSource dataSource = transactions.create(stop, h2());
        transactions.send(connectionFactory, "recovered", dataSource);

        restart("org.apache.karaf.services.transaction.atomikos", () -> AtomikosTransactions.close(dataSource));
        assertRecovered();
    }

    private void restart(String name, Runnable stopped) throws Exception {
        Bundle bundle = findBundleByName(name);
        bundle.stop();
        stopped.run();
        waitUntilRemoved("(name=test)");
        bundle.start();
        getOsgiService(CONNECTION_FACTORY, "(name=test)", 30000);
    }

    /**
     * The message is only visible once the prepared transaction is committed.
     */
    private void assertRecovered() throws Exception {
        Broker broker = new Broker(data());
        try {
            List<String> messages = List.of();
            for (int i = 0; i < 30 && messages.isEmpty(); i++) {
                messages = Broker.messages();
            }
            assertEquals(List.of("recovered"), messages);
        } finally {
            broker.stop();
        }
    }

    private void install(String transactionManager) throws Exception {
        installAndAssertFeature(transactionManager);
        installAndAssertFeature("jms");
        installActiveMQ();
    }

    private Object connectionFactory() throws Exception {
        configure("org.apache.karaf.jms", Map.of("name", "test", "type", "activemq", "url", Broker.URL, "pool", "activemq", "xa", "true"));
        return getOsgiService(CONNECTION_FACTORY, "(name=test)", 30000);
    }

    private Object h2() throws Exception {
        installAndAssertFeature("pax-jdbc-h2");
        return getOsgiService("org.osgi.service.jdbc.DataSourceFactory", "(osgi.jdbc.driver.class=org.h2.Driver)", 30000);
    }

}
