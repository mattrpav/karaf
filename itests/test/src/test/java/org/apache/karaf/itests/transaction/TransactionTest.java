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

import java.util.Arrays;
import java.util.Objects;

import org.apache.karaf.itests.BaseTest;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.ops4j.pax.exam.junit.PaxExam;
import org.ops4j.pax.exam.spi.reactors.ExamReactorStrategy;
import org.ops4j.pax.exam.spi.reactors.PerMethod;
import org.osgi.framework.Bundle;
import org.osgi.framework.namespace.PackageNamespace;
import org.osgi.framework.wiring.BundleWiring;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(PaxExam.class)
@ExamReactorStrategy(PerMethod.class)
public class TransactionTest extends BaseTest {

    private static final String TRANSACTION_MANAGER = "jakarta.transaction.TransactionManager";

    @Test
    public void services() throws Exception {
        installAndAssertFeature("transaction");
        for (String name : new String[] {TRANSACTION_MANAGER, "jakarta.transaction.UserTransaction",
                "jakarta.transaction.TransactionSynchronizationRegistry"}) {
            getOsgiService(name, null, 30000);
        }
        // javax.transaction.xa is part of the JDK, javax.transaction is not
        assertEquals(0, exporters("javax.transaction"));
        assertTrue(exporters("javax.transaction.xa") > 0);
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
        TwoDatabases databases = new TwoDatabases(getOsgiService(TRANSACTION_MANAGER, null, 30000), h2(), "xa" + System.nanoTime());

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
        RecoverableResource.commit(getOsgiService(TRANSACTION_MANAGER, null, 30000), first, second);
        assertEquals(1, first.getCommitted());
        assertEquals(0, second.getCommitted());

        Bundle bundle = findBundleByName("org.apache.karaf.services.transaction.geronimo");
        bundle.stop();
        bundle.start();

        // a new resource, so only the transaction log can complete the transaction
        RecoverableResource recovered = second.reopen();
        RecoverableResource.recover(getOsgiService(TRANSACTION_MANAGER, null, 30000), recovered);
        assertEquals(1, recovered.getCommitted());
        assertEquals(0, second.getCommitted());
    }

    @Test
    public void persistence() throws Exception {
        installAndAssertFeature("openjpa");
        installAndAssertFeature("transaction");
        JtaPersistence persistence = new JtaPersistence(getOsgiService(TRANSACTION_MANAGER, null, 30000), h2(), "jta" + System.nanoTime());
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
