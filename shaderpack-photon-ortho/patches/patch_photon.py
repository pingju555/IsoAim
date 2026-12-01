"""
Photon (低配photon-voxy-support.zip) orthographic-view compatibility patch.

Strategy
--------
BetterMap replaces GameRenderer.getProjectionMatrix() with a true orthographic
matrix (near = -1024, m[3][3] = 1, linear depth). Iris captures that matrix into
gbufferProjection and feeds its real inverse into gbufferProjectionInverse, so
the shader side already has correct matrices. Only two places bake in perspective
assumptions:

  A) space_conversion.glsl : linearize_depth*() use the hard-coded perspective
     formula with Iris's locked near=0.05.  Replaced by the inverse-projection
     method, which is exact for BOTH perspective and orthographic (verified
     numerically: it returns +view distance in both cases).

  B) lod_mod_support.glsl VOXY branch : combined_projection_matrix(_inverse)
     are rebuilt by hand with -1.0 in the perspective slot.  When the camera is
     orthographic (gbufferProjection[3][3] == 1) we fall back to the untouched
     gbuffer matrices instead; Voxy LOD depth is then excluded from comparisons.

The runtime discriminator is gbufferProjection[3][3]: 1.0 orthographic, 0.0
perspective. No compile-time flag, no Iris/BetterMap change, fully reversible.
"""
import os
import shutil
import zipfile

# ===== 发布版：按你的实际路径修改这三项 =====
# 原包（合法取得的 低配photon-voxy-support.zip）路径
SRC_ZIP = r"低配photon-voxy-support.zip"
# 打补丁后的输出路径
DST_ZIP = r"低配photon-voxy-support-正交兼容.zip"
# 临时解压工作目录（会在每次运行时清空重建）
WORK_ROOT = r"_photon_work"
# =============================================

ROOT = WORK_ROOT
SH = os.path.join(ROOT, "photon-voxy-support", "shaders")
PACK_ROOT = "photon-voxy-support"


def patch_space_conversion():
    path = os.path.join(SH, "include", "utility", "space_conversion.glsl")
    src = open(path, encoding="utf-8").read()

    start = src.index("float linearize_depth(float near, float far, float depth)")
    end = src.index("vec3 screen_to_view_space(")
    old = src[start:end]

    new = """// [BetterMap ortho patch] Depth linearisation via the inverse projection matrix.
// The original functions used the perspective-only formula (near*far)/(depth*(near-far)+far)
// with Iris's locked near=0.05. Under BetterMap's orthographic camera the real near is
// -1024 and depth is linear, so that formula produced meaningless values.
// The inverse-projection form below is exact for BOTH perspective and orthographic
// projections (verified numerically). Inlined here so it does not depend on
// screen_to_view_space_depth(), which is declared later in this file.
float linearize_depth(float depth) {
    float z_ndc = depth * 2.0 - 1.0;
    vec2 zw = z_ndc * gbufferProjectionInverse[2].zw + gbufferProjectionInverse[3].zw;
    return -zw.x / zw.y;
}

float linearize_depth(float near, float far, float depth) {
    return linearize_depth(depth);
}

float reverse_linear_depth(float linear_z) {
    // Forward-project a point on the view -Z axis: works for any projection.
    vec4 clip = gbufferProjection * vec4(0.0, 0.0, -linear_z, 1.0);
    return clip.z / clip.w * 0.5 + 0.5;
}

float reverse_linear_depth(float near, float far, float linear_z) {
    return reverse_linear_depth(linear_z);
}

// Approximate linear depth (DrDesten) retained for API compatibility; now exact.
float linearize_depth_fast(float depth) { return linearize_depth(depth); }
float linearize_depth_fast(float near, float depth) { return linearize_depth(depth); }

"""
    assert "float linearize_depth(float near, float far, float depth)" in old
    open(path, "w", encoding="utf-8").write(src[:start] + new + src[end:])
    print("patched space_conversion.glsl (%d -> %d chars)" % (len(old), len(new)))


def patch_lod_support():
    path = os.path.join(SH, "include", "misc", "lod_mod_support.glsl")
    src = open(path, encoding="utf-8").read()

    p_start = src.index("mat4 combined_projection_matrix = mat4(")
    p_end = src.index("#define combined_depth_tex", p_start)
    old = src[p_start:p_end]

    new = """// [BetterMap ortho patch] Runtime orthographic fallback.
// gbufferProjection[3][3] == 1.0 for orthographic, 0.0 for perspective.
// The hand-rebuilt matrices below assume a perspective Z/W column (-1.0); under
// orthographic they are invalid, so fall back to the untouched gbuffer matrices.
bool bm_is_orthographic() { return gbufferProjection[3][3] > 0.5; }

// Ternary keeps this a single constant-shape expression (original pack already
// initialises these globals from gbufferProjection uniforms). GLSL ES 3.00
// allows ?: on mat4. Orthographic cameras skip the perspective-only rebuild.
mat4 combined_projection_matrix = gbufferProjection[3][3] > 0.5
    ? gbufferProjection
    : mat4(
    vec4(gbufferProjection[0][0], 0.0, 0.0, 0.0),
    vec4(0.0, gbufferProjection[1][1], 0.0, 0.0),
    vec4(
        gbufferProjection[2][0],
        gbufferProjection[2][1],
        (combined_far + combined_near) / (combined_near - combined_far),
        -1.0
    ),
    vec4(
        0.0,
        0.0,
        (2.0 * combined_far * combined_near) / (combined_near - combined_far),
        0.0
    )
);

mat4 combined_projection_matrix_inverse = gbufferProjection[3][3] > 0.5
    ? gbufferProjectionInverse
    : mat4(
    vec4(gbufferProjectionInverse[0][0], 0.0, 0.0, 0.0),
    vec4(0.0, gbufferProjectionInverse[1][1], 0.0, 0.0),
    vec4(
        0.0,
        0.0,
        0.0,
        -(combined_far - combined_near) / (2.0 * combined_far * combined_near)
    ),
    vec4(
        gbufferProjectionInverse[3][0],
        gbufferProjectionInverse[3][1],
        -1.0,
        (combined_far + combined_near) / (2.0 * combined_far * combined_near)
    )
);

"""
    assert "-1.0" in old and "combined_projection_matrix" in old
    open(path, "w", encoding="utf-8").write(src[:p_start] + new + src[p_end:])
    print("patched lod_mod_support.glsl (%d -> %d chars)" % (len(old), len(new)))


def patch_atmosphere_v2():
    """Fix the two remaining orthographic artefacts seen in-game:

    1) Yellow/brown wash over the whole ground = border_fog() uses scene_pos.xz
       (radial distance from camera) as fog density driver. Under orthographic
       projection every pixel should share the same view distance, so the xz
       term makes screen edges artificially foggy and mixes in the horizon tint.

    2) Radial cone of light = view direction is reconstructed as
       normalize(position_scene - cameraPos), i.e. a ray FROM the eye to each
       pixel. That is correct for perspective, but an orthographic camera has
       parallel rays: every pixel shares the camera forward vector. Feeding the
       radial vector into atmosphere scattering / crepuscular rays sweeps mu
       from -0.6 to -1.0 across the screen, producing a cone-shaped patch.

    The fix is gated by bm_is_orthographic() so the perspective path is untouched.
    """
    # ---- (0) shared helper: camera forward in world/scene space ----
    lod = os.path.join(SH, "include", "misc", "lod_mod_support.glsl")
    src = open(lod, encoding="utf-8").read()
    anchor = "bool bm_is_orthographic() { return gbufferProjection[3][3] > 0.5; }"
    assert anchor in src
    helper = anchor + """

// [BetterMap ortho patch v2] Camera forward vector in scene/world space.
// gbufferModelViewInverse[2].xyz is view-space +Z (pointing backwards) in world
// space; negate it to get the direction the camera looks along. Under the
// orthographic camera all view rays are parallel to this vector.
vec3 bm_camera_forward() {
    return normalize(-gbufferModelViewInverse[2].xyz);
}
"""
    src = src.replace(anchor, helper, 1)
    open(lod, "w", encoding="utf-8").write(src)
    print("patched lod_mod_support.glsl: bm_camera_forward()")

    # ---- (1) d4: direction_world ----
    d4 = os.path.join(SH, "program", "d4_deferred_shading.fsh")
    src = open(d4, encoding="utf-8").read()
    old = """    vec3 direction_world =
        normalize(position_scene - gbufferModelViewInverse[3].xyz);"""
    assert old in src, "d4 direction_world anchor missing"
    new = """    // [BetterMap ortho patch v2] Orthographic rays are parallel (camera forward);
    // perspective keeps the radial eye->pixel direction. This is the source of
    // the cone-shaped atmospheric patch in ortho view.
    vec3 direction_world = bm_is_orthographic() && depth != 1.0
        ? bm_camera_forward()
        : normalize(position_scene - gbufferModelViewInverse[3].xyz);"""
    src = src.replace(old, new, 1)
    open(d4, "w", encoding="utf-8").write(src)
    print("patched d4_deferred_shading.fsh: direction_world")

    # ---- (2) simple_fog: border_fog overload taking view distance ----
    fog = os.path.join(SH, "include", "fog", "simple_fog.glsl")
    src = open(fog, encoding="utf-8").read()
    close = """    return fog;
}

vec4 common_fog(float view_dist, const bool sky) {"""
    assert close in src, "simple_fog anchor missing"
    overload = """    return fog;
}

// [BetterMap ortho patch v2] Orthographic variant driven by the parallel view
// distance instead of the radial xz distance. The original border_fog() uses
// length(scene_pos.xz): under ortho that grows across the screen even though
// every ray travels the same distance, creating a yellow horizon wash.
float border_fog_ortho(float view_distance, vec3 world_dir) {
    // [BetterMap ortho patch v3] Border fog is a horizon effect: it fades the
    // ground towards the sky colour with horizontal distance in a perspective
    // camera. The orthographic view looks straight down at a bounded patch of
    // ground, has no horizon, and every ray travels the same distance, so any
    // fog here is spurious. Worse, the horizon colour is sampled from the sky
    // LUT along world_dir; with the parallel camera-forward direction that
    // sample is the ground-side (black) entry, which painted the whole main
    // rendering area black. Disabling it entirely keeps the terrain colour.
    return 1.0;
}

vec4 common_fog(float view_dist, const bool sky) {"""
    src = src.replace(close, overload, 1)
    open(fog, "w", encoding="utf-8").write(src)
    print("patched simple_fog.glsl: border_fog_ortho")

    # route the d4 call site through the ortho variant
    src = open(d4, encoding="utf-8").read()
    old = "        float border_fog = border_fog(position_scene, direction_world);"
    assert old in src, "d4 border_fog call missing"
    new = """        // [BetterMap ortho patch v2] use parallel view distance in ortho view
        float border_fog = bm_is_orthographic()
            ? border_fog_ortho(view_distance, direction_world)
            : border_fog(position_scene, direction_world);"""
    src = src.replace(old, new, 1)
    open(d4, "w", encoding="utf-8").write(src)
    print("patched d4_deferred_shading.fsh: border_fog call")

    # ---- (3) c0_vl: volumetric fog ray direction ----
    # world_start_pos is the camera; world_end_pos is the reconstructed pixel.
    # Under ortho, rebuild the ray so it starts on the near plane along the
    # parallel view direction and keeps the same length as the view distance.
    vl = os.path.join(SH, "program", "c0_vl.fsh")
    src = open(vl, encoding="utf-8").read()
    old = """    vec3 world_start_pos = gbufferModelViewInverse[3].xyz + cameraPosition;
    vec3 world_end_pos = world_pos;"""
    assert old in src, "c0_vl ray anchor missing"
    new = """    // [BetterMap ortho patch v2] Orthographic volumetric rays start on the
    // near plane and run parallel to the camera, not radially from the eye.
    // Keeping world_end_pos fixed and sliding the start back along the view
    // direction preserves the ray length (= view distance) for fog integration.
    vec3 world_start_pos = gbufferModelViewInverse[3].xyz + cameraPosition;
    vec3 world_end_pos = world_pos;
    if (bm_is_orthographic() && !is_lod) {
        float ray_len = max0(screen_to_view_space_depth(
            gbufferProjectionInverse, depth0));
        world_start_pos = world_end_pos - bm_camera_forward() * ray_len;
    }"""
    src = src.replace(old, new, 1)
    open(vl, "w", encoding="utf-8").write(src)
    print("patched c0_vl.fsh: volumetric ray")


def patch_ortho_v4():
    """v3 still black: two independent NaN/extinction sources in the terrain path.

    1) d4 border fog: even though border_fog_ortho() returns 1.0, GLSL
       mix(NaN, frag, 1.0) is still NaN. With a straight-down camera-forward
       direction, project_sky() calls normalize(vec2(0,0)) -> NaN, so
       border_fog_color is NaN and the whole terrain goes black. Fix: skip the
       ENTIRE border-fog block in orthographic view.

    2) c0_vl volumetric fog: ortho near=-1024/far=1024 makes
       screen_to_view_space_depth() return up to ~2048 blocks; the parallel
       raymarch then starts far above the atmosphere and accumulates full
       extinction (transmittance -> 0) => black terrain. LOD pixels use a
       different branch, which is why only the main render area was black.
       Fix: disable volumetric fog for non-LOD ortho pixels.
    """
    # ---- (1) d4: guard the whole border fog block ----
    d4 = os.path.join(SH, "program", "d4_deferred_shading.fsh")
    src = open(d4, encoding="utf-8").read()
    start = src.index("#ifdef BORDER_FOG")
    end = src.index("        vec4 fog = common_fog(view_distance, false);", start)
    old = src[start:end]
    assert "bm_is_orthographic()" in old and "border_fog_ortho" in old
    new = """#ifdef BORDER_FOG
        // [BetterMap ortho patch v4] Skip the entire border-fog block in
        // orthographic view. v3 only zeroed the weight, but border_fog_color is
        // computed from project_sky(direction_world); with a straight-down
        // camera-forward direction its xz is (0,0) and normalize() returns NaN.
        // GLSL mix(NaN, frag, 1.0) is still NaN, which painted terrain black.
        if (!bm_is_orthographic()) {
#if defined WORLD_OVERWORLD
            vec3 horizon_dir = normalize(
                vec3(direction_world.xz, min(direction_world.y, -0.1)).xzy
            );
            vec3 horizon_color = texture(colortex4, project_sky(horizon_dir)).rgb;

            float horizon_factor =
                linear_step(0.1, 1.0, exp(-75.0 * sqr(sun_dir.y + 0.0496)));
            horizon_factor = clamp01(horizon_factor + step(0.01, rainStrength));
            horizon_factor =
                max(horizon_factor,
                    dampen(linear_step(0.15, 0.05, direction_world.y)));

            vec3 border_fog_color =
                mix(atmosphere, horizon_color, sqr(horizon_factor)) *
                (1.0 - biome_cave);
#else
            vec3 border_fog_color =
                texture(colortex4, project_sky(direction_world)).rgb;
#endif
            float border_fog = border_fog(position_scene, direction_world);
            fragment_color = mix(border_fog_color, fragment_color, border_fog);
        }
#endif

"""
    src = src[:start] + new + src[end:]
    open(d4, "w", encoding="utf-8").write(src)
    print("patched d4_deferred_shading.fsh: whole border-fog block guarded")

    # ---- (2) c0_vl: disable ortho volumetric fog for non-LOD pixels ----
    vl = os.path.join(SH, "program", "c0_vl.fsh")
    src = open(vl, encoding="utf-8").read()
    anchor = """#if defined LPV_VL && defined COLORED_LIGHTS
    fog_scattering +=
        get_lpv_fog_scattering(world_start_pos, world_end_pos, dither);
#endif
}"""
    assert anchor in src, "c0_vl tail anchor missing"
    new_tail = """#if defined LPV_VL && defined COLORED_LIGHTS
    fog_scattering +=
        get_lpv_fog_scattering(world_start_pos, world_end_pos, dither);
#endif

    // [BetterMap ortho patch v4] Orthographic near=-1024/far=1024 makes
    // screen_to_view_space_depth() return up to ~2048 blocks; the parallel
    // raymarch would start far above the atmosphere and integrate full
    // extinction (transmittance -> 0), blacking out the main render area.
    // LOD pixels take the other branch, which is why only the main area was
    // black. Top-down ortho has no meaningful volume horizon: disable it.
    if (bm_is_orthographic() && !is_lod) {
        fog_scattering = vec3(0.0);
        fog_transmittance = vec3(1.0);
    }
}"""
    src = src.replace(anchor, new_tail, 1)
    open(vl, "w", encoding="utf-8").write(src)
    print("patched c0_vl.fsh: ortho volumetric fog disabled")


def patch_ortho_v5():
    """v4 removed the black blocks, but the ground darkens towards the bottom
    of the screen. Brightness grid from the in-game screenshots (20:53:55):
    top ~130, bottom ~14-20, monotonically decreasing with screen Y.

    Cause: light_levels.y (skylight) comes straight from the vanilla lightmap
    texture (data[3] in the gbuffer), which is only valid for blocks close to
    the player. A top-down orthographic camera shows hundreds of blocks; for
    distant fragments the sampled skylight is 0. That kills both the SH
    skylight term (get_skylight_falloff = skylight^2) and the distant shadow
    fallback (get_lightmap_shadows -> 0), producing a hard dark band.

    Fix: in orthographic view (non-LOD, daytime), raise skylight to a floor
    so the far terrain stays evenly lit. Block light and sun shadows are
    preserved; the perspective path is untouched.
    """
    d4 = os.path.join(SH, "program", "d4_deferred_shading.fsh")
    src = open(d4, encoding="utf-8").read()
    anchor = "        vec2 light_levels = data[3];\n"
    assert anchor in src, "d4 light_levels anchor missing"
    insert = anchor + """
        // [BetterMap ortho patch v5] The vanilla lightmap texture only covers
        // blocks near the player. In a top-down orthographic view the visible
        // ground extends hundreds of blocks, so distant fragments sample
        // skylight = 0 and fade to black (the dark band towards screen bottom).
        // Give skylight a daylight floor in ortho; keep blocklight and sun
        // shadows. LOD pixels keep their own lightmap path.
        if (bm_is_orthographic() && depth != 1.0
#ifdef LOD_MOD_ACTIVE
            && !is_lod
#endif
        ) {
            float bm_day = smoothstep(-0.05, 0.15, sun_dir.y);
            // v6: must clear 14.5/15 = 0.9667, otherwise
            // get_lightmap_shadows() = smoothstep(13.5/15, 14.5/15, skylight)
            // returns a small fraction (0.92 -> ~0.17) and paints the ground
            // dark. Use 1.0, not 0.92.
            light_levels.y = max(light_levels.y, bm_day);
        }
"""
    src = src.replace(anchor, insert, 1)
    open(d4, "w", encoding="utf-8").write(src)
    print("patched d4_deferred_shading.fsh: ortho skylight floor")


def patch_ortho_v6():
    """v5 (skylight floor) changed nothing => light_levels is not the dark
    source. Brightness grid is a top-to-bottom gradient (130 -> 11) fixed in
    SCREEN space, symmetric left/right: that points at the screen-space AO
    pass (d3_ao) rather than any world/lightmap quantity.

    GTAO computes ray steps as view-space offsets projected back to screen via
    view_to_screen_space(view_pos + offset). Under the orthographic camera the
    view-space z is ~hundreds of blocks, ao_radius saturates, but the ray steps
    (GTAO_RADIUS, a few blocks) are sub-pixel in the huge ortho frustum, so the
    samples collapse and AO degenerates into a large dark lobe.

    Fix: in d4, for orthographic non-LOD terrain, force AO and bent normal to
    neutral. Only the d4 consumer is changed; the perspective path is intact.
    """
    d4 = os.path.join(SH, "program", "d4_deferred_shading.fsh")
    src = open(d4, encoding="utf-8").read()

    anchor = """        // Sense check bent normal
        if (dot(bent_normal, normal) < eps) {
            bent_normal = normal;
        }
"""
    assert anchor in src, "d4 bent-normal anchor missing"
    new = anchor + """
        // [BetterMap ortho patch v6] GTAO is a screen-space pass whose ray
        // steps are view-space offsets reprojected to screen. Under the
        // orthographic camera (view z ~ hundreds of blocks, huge frustum) the
        // steps collapse to sub-pixel and AO degenerates into a large dark
        // lobe fixed in screen space. Neutralise AO on ortho terrain only.
        if (bm_is_orthographic() && depth != 1.0
#ifdef LOD_MOD_ACTIVE
            && !is_lod
#endif
        ) {
            ao = 1.0;
            ambient_sss = 0.0;
            bent_normal = normal;
        }
"""
    src = src.replace(anchor, new, 1)
    open(d4, "w", encoding="utf-8").write(src)
    print("patched d4_deferred_shading.fsh: ortho AO neutralised")


def repack():
    src_zip, dst_zip = SRC_ZIP, DST_ZIP

    with zipfile.ZipFile(src_zip) as zin:
        names = zin.namelist()
        data = {n: zin.read(n) for n in names}

    # overwrite the patched shaders into the archived byte map
    for rel in ["shaders/include/utility/space_conversion.glsl",
                "shaders/include/misc/lod_mod_support.glsl",
                "shaders/include/fog/simple_fog.glsl",
                "shaders/program/d4_deferred_shading.fsh",
                "shaders/program/c0_vl.fsh"]:
        key = PACK_ROOT + "/" + rel
        assert key in data, key
        disk = os.path.join(ROOT, key.replace("/", os.sep))
        data[key] = open(disk, "rb").read()

    # write a provenance note into the pack
    note = ("Photon orthographic-view compatibility patch v6, 2026-12-01.\n"
            "Patched: space_conversion.glsl (inverse-projection depth),\n"
            "         lod_mod_support.glsl (ortho fallback + camera forward helper),\n"
            "         simple_fog.glsl (border_fog_ortho helper, unused by v4),\n"
            "         d4_deferred_shading.fsh (parallel direction_world on terrain,\n"
            "                                  radial on sky; whole border-fog\n"
            "                                  block skipped in ortho),\n"
            "         c0_vl.fsh (ortho volumetric fog disabled for non-LOD pixels).\n"
            "Detection: gbufferProjection[3][3] == 1.0 => orthographic.\n"
            "v4 fix: v3 zeroed the border-fog weight but border_fog_color was\n"
            "still computed via project_sky(downward dir) -> normalize(0,0) = NaN;\n"
            "mix(NaN, frag, 1.0) is NaN. Also c0_vl's ortho ray length up to 2048\n"
            "blocks made volumetric transmittance -> 0. Both blacked out the main\n"
            "render area. v5 fix (ineffective): daylight skylight floor for\n"
            "non-LOD ortho pixels; skylight threshold corrected to 1.0 in v6.\n"
            "v6 fix: screen-space GTAO degenerates under the huge ortho frustum\n"
            "(view-space ray steps collapse to sub-pixel) into a large dark\n"
            "lobe; neutralise AO/bent normal on ortho non-LOD terrain.\n"
            "Perspective path is untouched. Original pack kept as\n"
            "低配photon-voxy-support.zip.\n")
    data[PACK_ROOT + "/ORTHO_PATCH_README.txt"] = note.encode("utf-8")

    with zipfile.ZipFile(dst_zip, "w", zipfile.ZIP_DEFLATED) as zout:
        for n in names:
            zout.writestr(n, data[n])
        zout.writestr(PACK_ROOT + "/ORTHO_PATCH_README.txt", data[PACK_ROOT + "/ORTHO_PATCH_README.txt"])

    print("repacked ->", dst_zip)
    print("entries:", len(names) + 1)


def fresh_extract():
    """Always re-extract from the pristine original zip so the patch is idempotent."""
    src_zip = SRC_ZIP
    shutil.rmtree(ROOT, ignore_errors=True)
    with zipfile.ZipFile(src_zip) as zin:
        zin.extractall(ROOT)
    print("re-extracted pristine pack")


if __name__ == "__main__":
    fresh_extract()
    patch_space_conversion()
    patch_lod_support()
    patch_atmosphere_v2()
    patch_ortho_v4()
    patch_ortho_v5()
    patch_ortho_v6()
    repack()
