package appeng.core.sync.packets;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class PacketPartialItemTest
{
	@Test
	public void readsPageCountAsAnUnsignedByte()
	{
		assertEquals(128, packetWithPageAndCount(0, 128).getPageCount());
		assertEquals(255, packetWithPageAndCount(254, 255).getPageCount());
	}

	@Test
	public void readsPageIndexAsAnUnsignedByte()
	{
		assertEquals(254, packetWithPageAndCount(254, 255).getPage());
	}

	@Test(expected = IllegalArgumentException.class)
	public void rejectsPageCountsAboveTheWireFormatLimit()
	{
		new PacketPartialItem(0, 256, new byte[0]);
	}

	@Test(expected = IllegalArgumentException.class)
	public void rejectsPageIndexesOutsideThePageCount()
	{
		new PacketPartialItem(2, 2, new byte[0]);
	}

	private static PacketPartialItem packetWithPageAndCount(final int page, final int pageCount)
	{
		final ByteBuf stream = Unpooled.buffer(2);
		stream.writeShort((pageCount << 8) | page);
		try
		{
			return new PacketPartialItem(stream);
		}
		finally
		{
			stream.release();
		}
	}
}
