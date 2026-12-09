package com.mojang.renderpearl.frontend.shaders;

import java.nio.ByteBuffer;

import com.mojang.blaze3d.pipeline.GlslCompiler;
import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.PolygonMode;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.util.ShaderCompileException;

/**
 * Browser shadow of the frontend pipeline validator.
 *
 * <p>The desktop validator runs the SPIR-V binary through SPIRV-Tools and then
 * cross-checks the reflected interface against the pipeline. The browser path
 * has GLSL instead of SPIR-V, so it validates the source container here and
 * performs the effective interface check by compiling the program in
 * WebGL2Device.compilePipeline. The checks that do not depend on SPIR-V stay in
 * this class so a bad pipeline still fails before any GL work starts.</p>
 */
public final class PipelineValidator {

	private PipelineValidator() {
	}

	public static void validateSPIRV(final String name, final ByteBuffer spv, final ShaderType type) throws ShaderCompileException {
		if (GlslCompiler.sourceOf(spv) == null) {
			throw new ShaderCompileException(
					type + " shader (" + name + ") is SPIR-V, but the WebGL2 backend compiles GLSL directly"
			);
		}
	}

	public static void validatePipelineCreateInfo(final DeviceInfo deviceInfo, final CompiledRenderPipeline.CreateInfo createInfo)
			throws ShaderCompileException {
		if (createInfo.polygonMode() == PolygonMode.WIREFRAME && !deviceInfo.features().wireframeFillMode()) {
			throw new ShaderCompileException("Device does not support wireframe fill mode");
		}
		if (createInfo.vertexBuffers().size() > CompiledRenderPipeline.CreateInfo.MAX_VERTEX_BUFFERS) {
			throw new ShaderCompileException("Binding more than " + CompiledRenderPipeline.CreateInfo.MAX_VERTEX_BUFFERS + " vertex buffers is not supported");
		}
		if (createInfo.attribBindings().size() > CompiledRenderPipeline.CreateInfo.MAX_VERTEX_ATTRIBS) {
			throw new ShaderCompileException("Binding more than " + CompiledRenderPipeline.CreateInfo.MAX_VERTEX_ATTRIBS + " vertex attribs is not supported");
		}
		int[] slots = new int[CompiledRenderPipeline.CreateInfo.MAX_VERTEX_BUFFERS];
		for (CompiledRenderPipeline.CreateInfo.VertexBuffer vertexBuffer : createInfo.vertexBuffers()) {
			if (vertexBuffer.bufferSlot() < 0 || vertexBuffer.bufferSlot() >= CompiledRenderPipeline.CreateInfo.MAX_VERTEX_BUFFERS) {
				throw new ShaderCompileException("Vertex buffer slot out of range: " + vertexBuffer.bufferSlot());
			}
			if (slots[vertexBuffer.bufferSlot()] != 0) {
				throw new ShaderCompileException("Multiple vertex buffers using slot " + vertexBuffer.bufferSlot());
			}
			if (vertexBuffer.stride() % CompiledRenderPipeline.CreateInfo.MIN_VERTEX_STRIDE_ALIGNMENT != 0) {
				throw new ShaderCompileException("Vertex buffer at slot " + vertexBuffer.bufferSlot() + " stride not aligned to minimum of "
						+ CompiledRenderPipeline.CreateInfo.MIN_VERTEX_STRIDE_ALIGNMENT);
			}
			slots[vertexBuffer.bufferSlot()] = vertexBuffer.stride();
		}
		boolean[] locations = new boolean[CompiledRenderPipeline.CreateInfo.MAX_VERTEX_ATTRIBS];
		for (CompiledRenderPipeline.CreateInfo.AttribBinding attrib : createInfo.attribBindings()) {
			if (attrib.bufferSlot() < 0 || attrib.bufferSlot() >= CompiledRenderPipeline.CreateInfo.MAX_VERTEX_BUFFERS) {
				throw new ShaderCompileException("Vertex attrib buffer slot out of bounds: " + attrib.bufferSlot());
			}
			if (slots[attrib.bufferSlot()] == 0) {
				throw new ShaderCompileException("Vertex attrib at location " + attrib.location()
						+ " uses buffer slot " + attrib.bufferSlot() + " that does not have a buffer");
			}
			if (attrib.location() < 0 || attrib.location() >= CompiledRenderPipeline.CreateInfo.MAX_VERTEX_ATTRIBS) {
				throw new ShaderCompileException("Vertex attrib location out of bounds: " + attrib.location());
			}
			if (locations[attrib.location()]) {
				throw new ShaderCompileException("Multiple vertex attribs using location " + attrib.location());
			}
			locations[attrib.location()] = true;
			if (attrib.offset() % attrib.format().byteAlignment() != 0) {
				throw new ShaderCompileException("Vertex attrib " + attrib.location() + " uses an offset not aligned to its format");
			}
			if (attrib.offset() + attrib.format().blockSize() > slots[attrib.bufferSlot()]) {
				throw new ShaderCompileException("Vertex attrib with location " + attrib.location() + " extends beyond buffer stride");
			}
		}
		if (createInfo.pushConstantsSize() > 128) {
			throw new ShaderCompileException("Maximum push constant size is 128 bytes");
		}
		for (CompiledRenderPipeline.CreateInfo.Uniform uniform : createInfo.uniforms()) {
			if (uniform.binding() < 0) {
				throw new ShaderCompileException("Uniform " + uniform.name() + " has a negative binding");
			}
		}
	}
}
