package com.mobius.software.telco.protocols.diameter.test.capabilities;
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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.junit.Test;

import com.mobius.software.telco.protocols.diameter.AsyncCallback;
import com.mobius.software.telco.protocols.diameter.CommandCode;
import com.mobius.software.telco.protocols.diameter.DiameterStack;
import com.mobius.software.telco.protocols.diameter.NetworkListener;
import com.mobius.software.telco.protocols.diameter.PeerStateEnum;
import com.mobius.software.telco.protocols.diameter.commands.DiameterMessage;
import com.mobius.software.telco.protocols.diameter.commands.commons.CapabilitiesExchangeRequest;

/**
 * RFC 6733 5.6: the side that connects sends CER, the server only answers CEA.
 * CER and CEA are counted by the stacks, sent and received.
 */
public class CapabilitiesExchangeTest extends NetworkTestBase
{
	private static final Logger logger = LogManager.getLogger(CapabilitiesExchangeTest.class);
	
	protected static final String serverListenerID = "1";
	
	// CERs received, per remote stack
	private ConcurrentHashMap<String, AtomicLong> cerReceived = new ConcurrentHashMap<String, AtomicLong>();
	
	/** server first, client up, down and up again, no CER from the server. */
	@Test
	public void testServerLinkSendsNoCER() throws Exception
	{
		super.setupServer();
		
		setupServerListener(node1_1);
		DiameterStack serverStack = remoteStacks.get(node1_1);
		
		// 1. server alone: nothing sent
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(counter(serverStack.getMessagesSentByType()), 0L);
		
		// 2. client up: CER, CEA
		super.setupLocal();
		super.addServerLink();
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(serverStack.getNetworkManager().getLink(localLinkID).getPeerState(),PeerStateEnum.OPEN);
		
		// 3. client down: the server answers its DPR and waits
		super.stopLocal();
		
		try
		{
			Thread.sleep(reconnectTimeout * 2 + 500);
		}
		catch(InterruptedException ex)
		{
			
		}
		assertEquals(serverStack.getNetworkManager().getLink(localLinkID).getPeerState(),PeerStateEnum.IDLE);
		
		// 4. client up again: CER, CEA
		super.setupLocal();
		super.addServerLink();
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(serverStack.getNetworkManager().getLink(localLinkID).getPeerState(),PeerStateEnum.OPEN);
		
		super.stopLocal();
		super.stopRemote();
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		// the server sent one CEA per CER it received and no CER of its own
		assertEquals(counter(cerReceived, node1_1).get(), 2L);
		assertEquals(counter(serverStack.getMessagesSentByType()) - counter(cerReceived, node1_1).get(), 0L);
	}
	
	/** server without a common application: the client resends its CER. */
	@Test
	public void testClientRetriesRejectedCER() throws Exception
	{
		super.setupServerS6a();
		
		setupServerListener(node1_1);
		DiameterStack serverStack = remoteStacks.get(node1_1);
		
		super.setupLocal();
		super.addServerLink();
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		// rejected with 5010, the client resends
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.IDLE);
		assertEquals(serverStack.getNetworkManager().getLink(localLinkID).getPeerState(),PeerStateEnum.IDLE);
		
		try
		{
			Thread.sleep(idleTimeout * 5);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.IDLE);
		assertEquals(serverStack.getNetworkManager().getLink(localLinkID).getPeerState(),PeerStateEnum.IDLE);
		
		super.stopLocal();
		super.stopRemote();
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		// about one CER per reconnect timeout, the server only answers
		assertTrue(counter(cerReceived, node1_1).get() <= 6L);
		assertTrue(counter(cerReceived, node1_1).get() >= 5L);
		assertEquals(counter(serverStack.getMessagesSentByType()) - counter(cerReceived, node1_1).get(), 0L);
	}
	
	private void setupServerListener(final String remoteID)
	{
		remoteStacks.get(remoteID).getNetworkManager().addNetworkListener(serverListenerID, new NetworkListener()
		{
			@Override
			public void onMessage(DiameterMessage message, String linkID, AsyncCallback callback)
			{
				if(message instanceof CapabilitiesExchangeRequest)
				{
					logger.info("Capabilities remote " + remoteID + ": CER received on link " + linkID);
					counter(cerReceived, remoteID).incrementAndGet();
				}
			}
		});
	}
	
	private static long counter(Map<String, Long> counters)
	{
		Long counter = counters.get(CommandCode.CAPABILITIES_EXCHANGE.name());
		if(counter==null)
			return 0L;
		
		return counter;
	}
	
	private static AtomicLong counter(ConcurrentHashMap<String, AtomicLong> counters, String key)
	{
		AtomicLong counter = counters.get(key);
		if(counter==null)
		{
			counters.putIfAbsent(key, new AtomicLong(0L));
			counter = counters.get(key);
		}
		
		return counter;
	}
}
