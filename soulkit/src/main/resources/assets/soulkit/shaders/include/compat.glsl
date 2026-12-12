// Version bridge for Soul's shaders, imported right after #version. 26.3 compiles every shader to
// SPIR-V with Vulkan rules (glslang defines VULKAN there): stage inputs/outputs need explicit
// locations, vertex inputs are bound by name and varyings by location, so a vertex/fragment pair
// must number its varyings alike. 26.2 links by name and gets no qualifier.
#ifdef VULKAN
#extension GL_ARB_separate_shader_objects : require
#define LOC(n) layout(location = n)
#else
#define LOC(n)
#endif
