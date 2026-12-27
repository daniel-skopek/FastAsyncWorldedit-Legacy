package com.worldcretornica.plotme_core.api;

public interface IPlotMe_GeneratorManager {
    int bottomX(String id, IWorld world);

    int bottomZ(String id, IWorld world);

    int topX(String id, IWorld world);

    int topZ(String id, IWorld world);
}
