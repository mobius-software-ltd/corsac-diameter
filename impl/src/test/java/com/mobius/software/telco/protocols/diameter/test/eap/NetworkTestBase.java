package com.mobius.software.telco.protocols.diameter.test.eap;

import java.net.InetAddress;
import java.util.Arrays;

import org.apache.log4j.BasicConfigurator;
import org.restcomm.cluster.IDGenerator;
import org.restcomm.cluster.UUIDGenerator;

import com.mobius.software.common.dal.timers.WorkerPool;
import com.mobius.software.telco.protocols.diameter.ApplicationIDs;
import com.mobius.software.telco.protocols.diameter.DiameterStack;
import com.mobius.software.telco.protocols.diameter.exceptions.DiameterException;
import com.mobius.software.telco.protocols.diameter.impl.DiameterStackImpl;
import com.mobius.software.telco.protocols.diameter.primitives.common.VendorSpecificApplicationId;
/*
 * Mobius Software LTD
 * Copyright 2019 - 2023, Mobius Software LTD and individual contributors
 * by the @authors tag.
 *
 * This program is free software: you can redistribute it and/or modify
 * under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation; either version 3 of
 * the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>
 */

/**
 * One server stack, one client stack, one TCP link, EAP only.
 */
public class NetworkTestBase
{
	protected DiameterStack serverStack;
	protected DiameterStack localStack;
	private WorkerPool workerPool;
	protected IDGenerator<?> generator = new UUIDGenerator();
	
	// sessions must not time out before the asserts
	protected Long idleTimeout = 5000L;
	protected Long responseTimeout = 1000L;
	protected Long reconnectTimeout = 1000L;
	
	protected static final String localLinkID = "1";
	
	protected static final String remoteRealm = "mobius-software.com";
	protected static final String server1Host = "server.mobius-software.com";
	
	protected static final String node1Address = "127.0.0.1";
	
	/** server stack: TCP server on serverPort, link from clientPort */
	public void setupRemote(int serverPort, int clientPort) throws Exception
	{
		BasicConfigurator.resetConfiguration();
		BasicConfigurator.configure();
		
		@SuppressWarnings("unused")
		Class<?> eapClazz = com.mobius.software.telco.protocols.diameter.impl.commands.eap.EAPRequestImpl.class;
		
		serverStack = new DiameterStackImpl(this.getClass().getClassLoader(), generator, getWorkerPool(), 4, server1Host, "Mobius Diameter", 0L, 10L, idleTimeout, responseTimeout, reconnectTimeout, 0L, 0L);
		serverStack.getNetworkManager().addLink(localLinkID, InetAddress.getByName(node1Address), clientPort, InetAddress.getByName(node1Address), serverPort, true, false, server1Host, remoteRealm, "local.mobius-software.com", remoteRealm, false);
		serverStack.getNetworkManager().registerApplication(localLinkID, Arrays.asList(new VendorSpecificApplicationId[] {}), Arrays.asList(new Long[] { Long.valueOf(ApplicationIDs.EAP) }), Arrays.asList(new Long[] {}), Package.getPackage("com.mobius.software.telco.protocols.diameter.commands.eap"), Package.getPackage("com.mobius.software.telco.protocols.diameter.impl.commands.eap"));
		serverStack.getNetworkManager().startLink(localLinkID);
	}
	
	/** client stack: TCP link from clientPort to serverPort */
	public void setupLocal(int serverPort, int clientPort) throws Exception
	{
		@SuppressWarnings("unused")
		Class<?> eapClazz = com.mobius.software.telco.protocols.diameter.impl.commands.eap.EAPRequestImpl.class;
		
		localStack = new DiameterStackImpl(this.getClass().getClassLoader(), generator, getWorkerPool(), 4, "local.mobius-software.com", "Mobius Diameter", 0L, 10L, idleTimeout, responseTimeout, reconnectTimeout, 0L, 0L);
		localStack.getNetworkManager().addLink(localLinkID, InetAddress.getByName(node1Address), serverPort, InetAddress.getByName(node1Address), clientPort, false, false, "local.mobius-software.com", remoteRealm, server1Host, remoteRealm, false);
		localStack.getNetworkManager().registerApplication(localLinkID, Arrays.asList(new VendorSpecificApplicationId[] {}), Arrays.asList(new Long[] { Long.valueOf(ApplicationIDs.EAP) }), Arrays.asList(new Long[] {}), Package.getPackage("com.mobius.software.telco.protocols.diameter.commands.eap"), Package.getPackage("com.mobius.software.telco.protocols.diameter.impl.commands.eap"));
		localStack.getNetworkManager().startLink(localLinkID);
	}
	
	private WorkerPool getWorkerPool()
	{
		if(workerPool==null)
		{
			workerPool = new WorkerPool("Diameter");
			workerPool.start(4);
		}
		
		return workerPool;
	}
	
	public void stopRemote() throws Exception
	{
		if(serverStack!=null)
		{
			serverStack.stop();
			serverStack = null;
		}
	}
	
	public void stopLocal() throws DiameterException
	{
		if(localStack!=null)
		{
			localStack.stop();
			localStack = null;
		}
	}
}
