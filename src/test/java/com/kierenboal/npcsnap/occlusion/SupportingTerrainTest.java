package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.rendering.DrawGeometry;
import com.kierenboal.npcsnap.rendering.*;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Collections;
import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;
import org.junit.Test;
import static com.kierenboal.npcsnap.TestProxies.*;
import static org.junit.Assert.*;

public class SupportingTerrainTest
{
	private static final SupportingFootprint SUPPORT = new SupportingFootprint(0,0,54,51,54,51);
	private OcclusionMask.Occluder surface(TerrainSurface terrain, int transmission)
	{
		OcclusionMask.Occluder o = new OcclusionMask.Occluder(
			new Rectangle(0,0,32,32),983.09f,"terrain plane=0",transmission,0x00ff00, null);
		o.terrain=terrain;
		return o;
	}
	private OcclusionMask prepared(OcclusionQuality quality, OcclusionMask.Occluder... occluders)
	{
		OcclusionMask mask=new OcclusionMask();
		MaskFixture.prepare(mask, Arrays.asList(occluders),quality,0,0,32,32,null,null);
		return mask;
	}
	@Test public void supportingGroundIsExcludedInEveryDecisionPath()
	{
		for(OcclusionQuality quality:OcclusionQuality.values())
		{
			if(quality==OcclusionQuality.OFF) continue;
			OcclusionMask mask=prepared(quality,surface(new TerrainSurface(0,0,54,51,false),0));
			assertEquals(0,mask.transmittanceAt(8,8,1102.99, null, null));
			assertEquals(255,mask.transmittanceAt(8,8,1102.99,null,SUPPORT));
			assertFalse(mask.transmittanceAt(8,8,1102.99,null,SUPPORT) == 0);
			assertEquals(0xff123456,mask.tintPixel(8,8,1102.99,0xff123456,null,SUPPORT));
			assertNotEquals(OcclusionMask.CellResult.OCCLUDED,mask.classifySample(mask.sampleX(8),8,1102.99,null,SUPPORT));
			int[] row=new int[mask.sampleStep()];
			mask.refinedSampleTransmittance(mask.sampleX(8),8,1102.99,row,null,SUPPORT);
			for(int value:row) assertEquals(255,value);
			MaskFixture.SampleDebug sample = MaskFixture.debugAt(mask, 8, 8, null, SUPPORT);
			assertEquals(Float.POSITIVE_INFINITY, sample.depth, 0);
			assertNull(sample.source);
			assertTrue(sample.supportingGroundExcluded);
			SupportingFootprint neighbour=new SupportingFootprint(0,0,55,51,55,51);
			assertEquals(0,mask.transmittanceAt(8,8,1102.99,null,neighbour));
		}
	}

	@Test
	public void diagnosticsPreserveDistinctSourceAndTerrainTieBreaks()
	{
		Rectangle bounds = new Rectangle(0, 0, 32, 32);
		OcclusionMask.Occluder first = new OcclusionMask.Occluder(bounds, 200f, "first", 0, 0, null);
		OcclusionMask.Occluder last = new OcclusionMask.Occluder(bounds, 200f, "last", 0, 0, null);
		first.terrain = new TerrainSurface(0, 0, 54, 50, false);
		last.terrain = new TerrainSurface(0, 0, 54, 51, false);
		OcclusionMask mask = prepared(OcclusionQuality.MEDIUM, first, last);

		MaskFixture.SampleDebug tied = MaskFixture.debugAt(mask, 8, 8, null, null);
		assertEquals(200f, tied.depth, 0f);
		assertEquals("first", tied.source);
		assertSame(last.terrain, tied.terrain);
		assertFalse(tied.supportingGroundExcluded);

		MaskFixture.SampleDebug excluded = MaskFixture.debugAt(mask, 8, 8, null, SUPPORT);
		assertEquals("first", excluded.source);
		assertSame(first.terrain, excluded.terrain);
		assertTrue(excluded.supportingGroundExcluded);
	}

	@Test public void foregroundHillsUpperSurfacesAndOtherWorldsRemainOccluders()
	{
		for(TerrainSurface terrain:new TerrainSurface[]{
			new TerrainSurface(0,0,54,50,false),new TerrainSurface(0,0,54,51,true),
			new TerrainSurface(0,1,54,51,false),new TerrainSurface(7,0,54,51,false),null})
		{
			OcclusionMask mask=prepared(OcclusionQuality.HIGH,surface(terrain,0));
			assertEquals(0,mask.transmittanceAt(8,8,1102.99,null,SUPPORT));
			assertNotNull(MaskFixture.debugAt(mask, 8,8,null,SUPPORT).source);
		}
	}
	@Test public void supportingTerrainDoesNotHideSceneryInTheSameCell()
	{
		OcclusionMask mask=prepared(OcclusionQuality.MEDIUM,
			surface(new TerrainSurface(0,0,54,51,false),0),surface(null,128));
		assertEquals(128,mask.transmittanceAt(8,8,1102.99,null,SUPPORT));
		assertNotEquals(0xff123456,mask.tintPixel(8,8,1102.99,0xff123456,null,SUPPORT));
		mask=prepared(OcclusionQuality.HIGH,surface(new TerrainSurface(0,0,54,51,false),128));
		assertEquals(0xff123456,mask.tintPixel(8,8,1102.99,0xff123456,null,SUPPORT));
	}
	@Test public void footprintsUseOwningSceneCoordinatesAndExactActorSize()
	{
		WorldView nested=proxy(WorldView.class,method("getId",7),method("getPlane",1));
		NPC actor=proxy(NPC.class,method("getFootprintSize",256),method("getWorldView",nested),
			method("getLocalLocation",new LocalPoint(1280,1536,nested)));
		RenderRequest request=request(actor,new LocalPoint(7000,6500));
		SupportingFootprint footprint=SupportingFootprint.capture(request,null);
		assertEquals(7,footprint.worldView); assertEquals(1,footprint.plane);
		assertEquals(9,footprint.minX); assertEquals(11,footprint.minY);
		assertEquals(10,footprint.maxX); assertEquals(12,footprint.maxY);
		assertFalse(footprint.contains(new TerrainSurface(0,1,9,11,false)));
		GameObject object=proxy(GameObject.class,method("getWorldView",nested),method("getPlane",1),
			method("getSceneMinLocation",new Point(3,4)),method("getSceneMaxLocation",new Point(5,7)));
		SupportingFootprint objectFootprint=SupportingFootprint.capture(request,object);
		assertEquals(3,objectFootprint.minX); assertEquals(7,objectFootprint.maxY);
	}
	@Test public void loggedCameraAndTargetKeepTheirSupportingSlopeButNotForegroundTerrain()
	{
		// Values from the user's GPU diagnostics; the controlled terrain depths reproduce the bad comparison.
		double circle=Perspective.SINE14.length;
		Client client=proxy(Client.class,method("isGpu",true),method("getCameraYaw",5682),method("getCameraPitch",724),
			method("getCameraFpYaw",(float)(5682*Math.PI*2/circle)),method("getCameraFpPitch",(float)(724*Math.PI*2/circle)),
			method("getCameraFpX",7837.0146484375f),method("getCameraFpY",7191.58837890625f),
			method("getCameraFpZ",-635.3372192382812f),method("getScale",983),
			method("getViewportWidth",782),method("getViewportHeight",503));
		WorldView view=proxy(WorldView.class,method("getId",0),method("getPlane",0));
		NPC actor=proxy(NPC.class,method("getModelHeight",202),method("getFootprintSize",1),
			method("getWorldView",view),method("getLocalLocation",new LocalPoint(6976,6592,view)));
		RenderRequest request=request(actor,new LocalPoint(6976,6592,view));
		Rectangle bounds=new Rectangle(358,145,66,192);
		BufferedImage sprite=new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB); sprite.setRGB(0,0,0xffabcdef);
		PreparedDraw draw=new PreparedDraw(request,new RenderResult(DrawGeometry.rectangular(bounds),sprite,
			new Rectangle(-36,-206,73,218)),1, null);
		SceneProjection depth=new SceneProjection(client);
		for(boolean supporting:new boolean[]{true,false})
		{
			OcclusionMask mask=new OcclusionMask();
			OcclusionMask.Occluder terrain=new OcclusionMask.Occluder(bounds,983.09f,"terrain plane=0", 0, 0xFFFFFF, null);
			terrain.terrain=new TerrainSurface(0,0,54,supporting ? 51 : 50,false);
			MaskFixture.prepare(mask, Collections.singletonList(terrain),OcclusionQuality.MEDIUM,
				0,0,782,503,null,null);
			SpriteFrameBuffer frame=new SpriteFrameBuffer(mask,
				prepared->DepthSurface.from(depth,prepared,-248));
			for(boolean debug:new boolean[]{false,true})
			{
				frame.begin(782,503);frame.blit(draw,0,0,782,503,debug, false);
				assertEquals(supporting ? 0xffabcdef : debug ? new java.awt.Color(255,32,32,150).getRGB() : 0,
					frame.image().getRGB(375,289));
			}
		}
	}
	private RenderRequest request(Renderable actor, LocalPoint point)
	{
		Model model=proxy(Model.class,method("getVerticesCount",2),method("getVerticesY",new float[]{0,-202}),method("getVerticesX",new float[]{-20,20}),method("getVerticesZ",new float[]{0,0}));
		return new RenderRequest(actor,model,point,0,0,0,0,-1,-1,-1,-1,-1,VerticalAnchor.BOTTOM, false);
	}
}
