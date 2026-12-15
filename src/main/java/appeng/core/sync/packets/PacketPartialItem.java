/*
 * This file is part of Applied Energistics 2.
 * Copyright (c) 2013 - 2014, AlgorithmX2, All rights reserved.
 *
 * Applied Energistics 2 is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Applied Energistics 2 is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Applied Energistics 2.  If not, see <http://www.gnu.org/licenses/lgpl>.
 */

package appeng.core.sync.packets;

import appeng.container.AEBaseContainer;
import appeng.core.sync.AppEngPacket;
import appeng.core.sync.network.INetworkInfo;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.entity.player.EntityPlayer;

public class PacketPartialItem extends AppEngPacket
{
	private static final int MAX_PAGE_COUNT = 0xFF;
	public static final int MAX_PAGE_SIZE = 30000;
	private final short pageNum;
	private final byte[] data;

	// automatic.
	public PacketPartialItem(final ByteBuf stream)
	{
		if (stream.readableBytes() < Short.BYTES)
			throw new IllegalArgumentException("Partial-item packet is missing its page header");

		this.pageNum = stream.readShort();
		if (this.getPageCount() < 1 || this.getPage() >= this.getPageCount())
			throw new IllegalArgumentException("Invalid partial-item page " + this.getPage() + " of " + this.getPageCount());

		final int dataSize = stream.readableBytes();
		if (dataSize > MAX_PAGE_SIZE)
			throw new IllegalArgumentException("Partial-item page exceeds the maximum size of " + MAX_PAGE_SIZE + " bytes");

		stream.readBytes(this.data = new byte[dataSize]);
	}

	// api
	public PacketPartialItem(final int page, final int maxPages, final byte[] buf)
	{
		if (maxPages < 1 || maxPages > MAX_PAGE_COUNT || page < 0 || page >= maxPages)
			throw new IllegalArgumentException("Invalid partial-item page " + page + " of " + maxPages);
		if (buf == null || buf.length > MAX_PAGE_SIZE)
			throw new IllegalArgumentException("Partial-item page data must be non-null and at most " + MAX_PAGE_SIZE + " bytes");

		final ByteBuf data = Unpooled.buffer();

		this.pageNum = (short) (page | maxPages << 8);
		this.data = buf;
		data.writeInt(this.getPacketID());
		data.writeShort(this.pageNum);
		data.writeBytes(buf);

		this.configureWrite(data);
	}

	@Override
	public void serverPacketData(final INetworkInfo manager, final AppEngPacket packet, final EntityPlayer player)
	{
		if (player.openContainer instanceof AEBaseContainer)
			((AEBaseContainer) player.openContainer).postPartial(this);
	}

	// TODO gamerforEA code start
	public int getPage()
	{
		return this.pageNum & 0xFF;
	}
	// TODO gamerforEA code end

	public int getPageCount()
	{
		// TODO gamerforEA code replace, old code:
		// return this.pageNum >> 8;
		return (this.pageNum & 0xFFFF) >>> 8;
		// TODO gamerforEA code end
	}

	public int getSize()
	{
		return this.data.length;
	}

	public int write(final byte[] buffer, final int cursor)
	{
		System.arraycopy(this.data, 0, buffer, cursor, this.data.length);
		return cursor + this.data.length;
	}
}
