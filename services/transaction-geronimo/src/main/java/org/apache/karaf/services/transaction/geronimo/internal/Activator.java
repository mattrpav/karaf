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
package org.apache.karaf.services.transaction.geronimo.internal;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Dictionary;
import java.util.HashMap;
import java.util.Map;

import jakarta.transaction.TransactionManager;
import jakarta.transaction.TransactionSynchronizationRegistry;
import jakarta.transaction.UserTransaction;

import org.apache.geronimo.transaction.log.HOWLLog;
import org.apache.geronimo.transaction.log.UnrecoverableLog;
import org.apache.geronimo.transaction.manager.GeronimoTransactionManager;
import org.apache.geronimo.transaction.manager.RecoverableTransactionManager;
import org.apache.geronimo.transaction.manager.TransactionLog;
import org.apache.geronimo.transaction.manager.XidFactory;
import org.apache.geronimo.transaction.manager.XidFactoryImpl;
import org.apache.karaf.util.tracker.BaseActivator;
import org.apache.karaf.util.tracker.annotation.Managed;
import org.apache.karaf.util.tracker.annotation.ProvideService;
import org.apache.karaf.util.tracker.annotation.RequireService;
import org.apache.karaf.util.tracker.annotation.Services;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.cm.ManagedService;

/**
 * Registers the Geronimo transaction manager. The PID and the properties are the ones of Pax TransX.
 */
@Services(
        requires = @RequireService(ConfigurationAdmin.class),
        provides = {
                @ProvideService(TransactionManager.class),
                @ProvideService(TransactionSynchronizationRegistry.class),
                @ProvideService(UserTransaction.class),
                @ProvideService(RecoverableTransactionManager.class)
        }
)
@Managed(Activator.PID)
public class Activator extends BaseActivator implements ManagedService {

    static final String PID = "org.ops4j.pax.transx.tm.geronimo";

    private static final String PREFIX = "org.apache.geronimo.tm.";
    private static final String HOWL = PREFIX + "howl.";

    private static final int MAX_TM_ID_LENGTH = 64;

    private volatile HOWLLog log;

    @Override
    protected void doStart() throws Exception {
        ensureStartupConfiguration(PID);

        int timeout = getInt(PREFIX + "timeout", 600);
        if (timeout <= 0) {
            throw new IllegalArgumentException(PREFIX + "timeout must be greater than zero");
        }
        // recovery only handles transactions with the same id
        String tmId = getString(PREFIX + "tmid", PID);
        XidFactory xidFactory = new XidFactoryImpl(
                tmId.substring(0, Math.min(tmId.length(), MAX_TM_ID_LENGTH)).getBytes(StandardCharsets.UTF_8));

        TransactionLog transactionLog;
        if (getBoolean(PREFIX + "recoverable", false)) {
            log = createLog(xidFactory);
            log.doStart();
            transactionLog = log;
        } else {
            transactionLog = new UnrecoverableLog();
        }

        register(new Class[] {
                TransactionManager.class,
                TransactionSynchronizationRegistry.class,
                UserTransaction.class,
                RecoverableTransactionManager.class
        }, new GeronimoTransactionManager(timeout, xidFactory, transactionLog));
    }

    private HOWLLog createLog(XidFactory xidFactory) throws Exception {
        String dir = getString(HOWL + "logFileDir", null);
        if (dir == null || !new File(dir).isAbsolute()) {
            throw new IllegalArgumentException(HOWL + "logFileDir must be an absolute directory");
        }
        return new HOWLLog(
                getString(HOWL + "bufferClassName", "org.objectweb.howl.log.BlockLogBuffer"),
                getInt(HOWL + "bufferSize", 4),
                getBoolean(HOWL + "checksumEnabled", true),
                getBoolean(HOWL + "adler32Checksum", true),
                getInt(HOWL + "flushSleepTime", 50),
                dir,
                getString(HOWL + "logFileExt", "log"),
                getString(HOWL + "logFileName", "transaction"),
                getInt(HOWL + "maxBlocksPerFile", -1),
                getInt(HOWL + "maxBuffers", 0),
                getInt(HOWL + "maxLogFiles", 2),
                getInt(HOWL + "minBuffers", 4),
                getInt(HOWL + "threadsWaitingForceThreshold", -1),
                getBoolean(PREFIX + "flushPartialBuffers", true),
                xidFactory,
                null);
    }

    @Override
    protected void doStop() {
        super.doStop();
        HOWLLog current = log;
        log = null;
        if (current != null) {
            try {
                current.doStop();
            } catch (Exception e) {
                logger.warn("Error closing the transaction log", e);
            }
        }
    }

    @Override
    public void updated(Dictionary<String, ?> properties) {
        // restarting breaks the active transactions, ignore the other properties (such as the file name)
        if (getConfiguration() == null || !toMap(getConfiguration()).equals(toMap(properties))) {
            super.updated(properties);
        }
    }

    private static Map<String, String> toMap(Dictionary<String, ?> properties) {
        Map<String, String> map = new HashMap<>();
        if (properties != null) {
            for (String key : Collections.list(properties.keys())) {
                if (key.startsWith(PREFIX)) {
                    map.put(key, properties.get(key).toString());
                }
            }
        }
        return map;
    }

}
