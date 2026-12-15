package com.gamerforea.ae.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class LongRingBufferTest
{
	@Test
	public void averageUsesOnlyAvailableSamples()
	{
		LongRingBuffer buffer = new LongRingBuffer(3);

		assertEquals(0L, buffer.getAverage());
		buffer.push(30L);
		assertEquals(30L, buffer.getAverage());
		buffer.push(50L);
		assertEquals(40L, buffer.getAverage());
	}

	@Test
	public void averageTracksTheMostRecentWindow()
	{
		LongRingBuffer buffer = new LongRingBuffer(3);
		buffer.push(10L);
		buffer.push(20L);
		buffer.push(30L);
		assertEquals(20L, buffer.getAverage());

		buffer.push(40L);
		assertEquals(30L, buffer.getAverage());
		buffer.push(50L);
		assertEquals(40L, buffer.getAverage());
	}

	@Test
	public void clearResetsSamplesAndWritePosition()
	{
		LongRingBuffer buffer = new LongRingBuffer(2);
		buffer.push(10L);
		buffer.push(20L);
		buffer.clear();

		assertEquals(0L, buffer.getAverage());
		buffer.push(30L);
		assertEquals(30L, buffer.getAverage());
	}
}
