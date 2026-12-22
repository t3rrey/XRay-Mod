package pro.mikey.xray.compat;

import net.irisshaders.iris.api.v0.IrisApi;
import net.irisshaders.iris.pipeline.IrisPipelines;
import net.irisshaders.iris.pipeline.programs.ShaderKey;
import pro.mikey.xray.core.OutlineRender;

/// Only loaded when Iris is installed, as it references Iris classes directly
public final class IrisCompat {
    static void init() {
        // Tells Iris which of the shader pack's programs to draw our pipelines with
        IrisPipelines.assignPipeline(OutlineRender.LINES_PIPELINE, ShaderKey.LINES);
        IrisPipelines.assignPipeline(OutlineRender.EDGES_PIPELINE, ShaderKey.BASIC_COLOR);
        IrisPipelines.assignPipeline(OutlineRender.TRANSLUCENT_EDGES_PIPELINE, ShaderKey.BASIC_COLOR);
    }

    static boolean isShaderPackInUse() {
        return IrisApi.getInstance().isShaderPackInUse();
    }
}
