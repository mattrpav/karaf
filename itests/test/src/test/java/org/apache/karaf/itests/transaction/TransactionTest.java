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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Dictionary;
import java.util.Hashtable;
import java.util.Map;
import java.util.Objects;

import javax.sql.DataSource;

import org.apache.karaf.itests.BaseTest;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.ops4j.pax.exam.junit.PaxExam;
import org.ops4j.pax.exam.spi.reactors.ExamReactorStrategy;
import org.ops4j.pax.exam.spi.reactors.PerMethod;
import org.osgi.framework.Bundle;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.namespace.PackageNamespace;
import org.osgi.framework.wiring.BundleWiring;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

@RunWith(PaxExam.class)
@ExamReactorStrategy(PerMethod.class)
public class TransactionTest extends BaseTest {

    private static final String TRANSACTION_MANAGER = "jakarta.transaction.TransactionManager";

    @Test
    public void services() throws Exception {
        services("transaction");
    }

    @Test
    public void atomikosServices() throws Exception {
        services("transaction-manager-atomikos");
    }

    private void services(String feature) throws Exception {
        installAndAssertFeature(feature);
        for (String name : new String[] {TRANSACTION_MANAGER, "jakarta.transaction.UserTransaction",
                "jakarta.transaction.TransactionSynchronizationRegistry"}) {
            getOsgiService(name, null, 30000);
        }
        // javax.transaction.xa is part of the JDK, javax.transaction is not
        assertEquals(0, exporters("javax.transaction"));
        assertTrue(exporters("javax.transaction.xa") > 0);
    }

    @Test
    public void restartOnChange() throws Exception {
        restartOnChange("transaction", "org.apache.karaf.transaction.geronimo", "org.apache.geronimo.tm.timeout", "300");
    }

    @Test
    public void atomikosRestartOnChange() throws Exception {
        restartOnChange("transaction-manager-atomikos", "org.apache.karaf.transaction.atomikos",
                "com.atomikos.icatch.default_jta_timeout", "20000");
    }

    private void restartOnChange(String feature, String pid, String key, String value) throws Exception {
        installAndAssertFeature(feature);
        Object transactionManager = getOsgiService(TRANSACTION_MANAGER, null, 30000);

        // File Install also updates the configuration, about a second after the installation
        update(pid, "other", "value");
        Thread.sleep(3000);
        assertSame(transactionManager, getOsgiService(TRANSACTION_MANAGER, null, 30000));

        update(pid, key, value);
        for (int i = 0; i < 60 && isCurrent(transactionManager); i++) {
            Thread.sleep(500);
        }
        assertNotSame(transactionManager, getOsgiService(TRANSACTION_MANAGER, null, 30000));
    }

    @Test
    public void legacyConfiguration() throws Exception {
        legacyConfiguration("transaction", "org.ops4j.pax.transx.tm.geronimo", Map.of(
                "org.apache.geronimo.tm.recoverable", "true",
                "org.apache.geronimo.tm.howl.maxBlocksPerFile", "512",
                "org.apache.geronimo.tm.howl.logFileDir", data("legacy").toString()), data("txlog"));
    }

    @Test
    public void atomikosLegacyConfiguration() throws Exception {
        legacyConfiguration("transaction-manager-atomikos", "org.ops4j.pax.transx.tm.atomikos", Map.of(
                "com.atomikos.icatch.log_base_dir", data("legacy").toString()), data("atomikos"));
    }

    private void legacyConfiguration(String feature, String pid, Map<String, String> properties, Path directory) throws Exception {
        Configuration configuration = getOsgiService(ConfigurationAdmin.class).getConfiguration(pid, null);
        configuration.update(new Hashtable<>(properties));
        installAndAssertFeature(feature);
        Object transactionManager = getOsgiService(TRANSACTION_MANAGER, null, 30000);
        assertTrue(Files.isDirectory(data("legacy")));

        // the configuration installed by the feature does not replace the legacy one
        Thread.sleep(3000);
        assertSame(transactionManager, getOsgiService(TRANSACTION_MANAGER, null, 30000));
        assertFalse(Files.exists(directory));

        configuration.delete();
        for (int i = 0; i < 60 && isCurrent(transactionManager); i++) {
            Thread.sleep(500);
        }
        assertNotSame(transactionManager, getOsgiService(TRANSACTION_MANAGER, null, 30000));
        assertTrue(Files.isDirectory(directory));
    }

    private static Path data(String name) {
        return Path.of(System.getProperty("karaf.data"), name);
    }

    private boolean isCurrent(Object transactionManager) {
        ServiceReference<?> reference = bundleContext.getServiceReference(TRANSACTION_MANAGER);
        return reference != null && bundleContext.getService(reference) == transactionManager;
    }

    private void update(String pid, String key, String value) throws Exception {
        Configuration configuration = getOsgiService(ConfigurationAdmin.class).getConfiguration(pid, null);
        Dictionary<String, Object> properties = configuration.getProperties();
        properties.put(key, value);
        configuration.update(properties);
    }

    private long exporters(String name) {
        return Arrays.stream(bundleContext.getBundles())
                .map(bundle -> bundle.adapt(BundleWiring.class))
                .filter(Objects::nonNull)
                .flatMap(wiring -> wiring.getCapabilities(PackageNamespace.PACKAGE_NAMESPACE).stream())
                .filter(capability -> name.equals(capability.getAttributes().get(PackageNamespace.PACKAGE_NAMESPACE)))
                .count();
    }

    @Test
    public void commitAndRollback() throws Exception {
        installAndAssertFeature("transaction");
        Object transactionManager = getOsgiService(TRANSACTION_MANAGER, null, 30000);
        commitAndRollback(transactionManager, new GeronimoTransactions(transactionManager));
    }

    @Test
    public void atomikosCommitAndRollback() throws Exception {
        installAndAssertFeature("transaction-manager-atomikos");
        Object transactionManager = getOsgiService(TRANSACTION_MANAGER, null, 30000);
        commitAndRollback(transactionManager, new AtomikosTransactions(transactionManager));
    }

    private void commitAndRollback(Object transactionManager, JtaDataSources dataSources) throws Exception {
        TwoDatabases databases = new TwoDatabases(transactionManager, dataSources, h2(), "xa" + System.nanoTime());

        databases.insert(true);
        assertEquals(1, databases.countFirst());
        assertEquals(1, databases.countSecond());

        databases.insert(false);
        assertEquals(1, databases.countFirst());
        assertEquals(1, databases.countSecond());
    }

    @Test
    public void recovery() throws Exception {
        installAndAssertFeature("transaction");
        RecoverableResource first = new RecoverableResource("first");
        RecoverableResource second = new RecoverableResource("second");
        second.setUnavailable();
        new GeronimoTransactions(getOsgiService(TRANSACTION_MANAGER, null, 30000)).commit(first, second);
        assertEquals(1, first.getCommitted());
        assertEquals(0, second.getCommitted());

        Bundle bundle = findBundleByName("org.apache.karaf.services.transaction.geronimo");
        bundle.stop();
        bundle.start();

        // a new resource, so only the transaction log can complete the transaction
        RecoverableResource recovered = second.reopen();
        new GeronimoTransactions(getOsgiService(TRANSACTION_MANAGER, null, 30000)).recover(recovered);
        assertEquals(1, recovered.getCommitted());
        assertEquals(0, second.getCommitted());
    }

    @Test
    public void atomikosRecovery() throws Exception {
        // short timeouts, the recovery starts once the transaction has expired
        Configuration configuration = getOsgiService(ConfigurationAdmin.class).getConfiguration("org.apache.karaf.transaction.atomikos", null);
        Dictionary<String, Object> properties = new Hashtable<>();
        properties.put("com.atomikos.icatch.log_base_dir", System.getProperty("karaf.data") + "/atomikos");
        properties.put("com.atomikos.icatch.default_jta_timeout", "2000");
        properties.put("com.atomikos.icatch.max_timeout", "2000");
        properties.put("com.atomikos.icatch.recovery_delay", "1000");
        properties.put("com.atomikos.icatch.oltp_max_retries", "1");
        properties.put("com.atomikos.icatch.oltp_retry_interval", "500");
        configuration.update(properties);
        installAndAssertFeature("transaction-manager-atomikos");

        Object h2 = h2();
        RecoverableResource first = new RecoverableResource("first");
        RecoverableResource second = new RecoverableResource("second");
        second.setUnavailable();
        AtomikosTransactions transactions = new AtomikosTransactions(getOsgiService(TRANSACTION_MANAGER, null, 30000));
        DataSource firstDataSource = transactions.create(first, h2);
        DataSource secondDataSource = transactions.create(second, h2);
        transactions.commit(firstDataSource, secondDataSource);
        assertEquals(1, first.getCommitted());
        assertEquals(0, second.getCommitted());

        Bundle bundle = findBundleByName("org.apache.karaf.services.transaction.atomikos");
        bundle.stop();
        AtomikosTransactions.close(firstDataSource);
        AtomikosTransactions.close(secondDataSource);
        bundle.start();

        // register the resource after the first recovery scans
        Thread.sleep(4000);

        // a new resource, so only the transaction log can complete the transaction
        RecoverableResource recovered = second.reopen();
        new AtomikosTransactions(getOsgiService(TRANSACTION_MANAGER, null, 30000)).create(recovered, h2);
        for (int i = 0; i < 60 && recovered.getCommitted() == 0; i++) {
            Thread.sleep(500);
        }
        assertEquals(1, recovered.getCommitted());
        assertEquals(0, second.getCommitted());
    }

    @Test
    public void persistence() throws Exception {
        installAndAssertFeature("openjpa");
        installAndAssertFeature("transaction");
        Object transactionManager = getOsgiService(TRANSACTION_MANAGER, null, 30000);
        persistence(transactionManager, new GeronimoTransactions(transactionManager));
    }

    @Test
    public void atomikosPersistence() throws Exception {
        installAndAssertFeature("openjpa");
        installAndAssertFeature("transaction-manager-atomikos");
        Object transactionManager = getOsgiService(TRANSACTION_MANAGER, null, 30000);
        persistence(transactionManager, new AtomikosTransactions(transactionManager));
    }

    private void persistence(Object transactionManager, JtaDataSources dataSources) throws Exception {
        JtaPersistence persistence = new JtaPersistence(transactionManager, dataSources, h2(), "jta" + System.nanoTime());
        try {
            persistence.store(1, true);
            persistence.store(2, false);
            assertTrue(persistence.exists(1));
            assertEquals(1, persistence.count());
        } finally {
            persistence.close();
        }
    }

    // an Object, the class is not available before the feature is installed
    private Object h2() throws Exception {
        installAndAssertFeature("pax-jdbc-h2");
        return getOsgiService("org.osgi.service.jdbc.DataSourceFactory", "(osgi.jdbc.driver.class=org.h2.Driver)", 30000);
    }

}
