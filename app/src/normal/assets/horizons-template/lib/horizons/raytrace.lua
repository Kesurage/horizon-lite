--[[ lib/horizons/raytrace.lua — Horizons ray-tracing system (Gen 1).

Two backends, one API:
  GPU  : fullscreen GLSL fragment path-tracer (love.graphics.newShader).
         Runs on every GLES 3 / WebGL 2 / desktop GL context — Mali, Adreno,
         PowerVR, Xclipse alike; no vendor extensions needed.
  CPU  : pure-Lua sphere/box intersection tracer (love.image), automatic
         fallback when the shader fails to compile, so a preview always
         renders something even on broken/ancient GPU drivers.

Scene model (both backends share it):
  Raytrace.scene = {
    spheres = {{ pos={x,y,z}, r=1, color={r,g,b}, emissive=0..1 } },
    boxes   = {{ pos={x,y,z}, size={x,y,z}, color={r,g,b} } },  -- size = half extents
    light   = { dir={x,y,z}, intensity=0..2 },
    camera  = { yaw=0, pitch=0, dist=6 },
    bounces = 2,   -- 1..4 path depth
  }

Usage:
  local Raytrace = require 'lib.horizons.raytrace'
  Raytrace.start()             -- love.load
  Raytrace.update(dt, cam)     -- love.update (adopt yaw/pitch/dist camera)
  Raytrace.draw()              -- love.draw, after your 2D pass
  Raytrace.stop()
]]

local Raytrace = { _VERSION = 'horizons-raytrace 1.0' }

local MAX_SPHERES = 6

-- ------------------------------------------------------------------ scene
Raytrace.scene = {
	spheres = {
		{ pos = { 0.0, 0.0, 0.0 },  r = 1.0,  color = { 0.92, 0.66, 0.31 }, emissive = 0.0 },
		{ pos = { 2.2, 0.4, -1.1 }, r = 0.8,  color = { 0.35, 0.62, 0.92 }, emissive = 0.0 },
		{ pos = { -2.1, 0.5, 0.9 }, r = 0.7,  color = { 0.42, 0.80, 0.55 }, emissive = 0.0 },
		{ pos = { 0.9, 2.6, -0.6 }, r = 0.35, color = { 1.0, 0.95, 0.85 },  emissive = 1.0 },
	},
	boxes = {
		{ pos = { 0.0, -1.02, 0.0 }, size = { 3.0, 0.06, 3.0 }, color = { 0.30, 0.30, 0.34 } },
	},
	light  = { dir = { 0.45, 0.8, 0.35 }, intensity = 1.15 },
	camera = { yaw = 0.6, pitch = 0.42, dist = 6.5 },
	bounces = 2,
}

Raytrace.backend = nil     -- 'gpu' | 'cpu', filled by start()
Raytrace.frames  = 0       -- frames drawn (CPU fallback re-traces periodically)
Raytrace.error   = nil     -- reason when the GPU backend is unavailable

-- camera basis shared by both backends
local function cameraBasis(cam)
	local cp = math.cos(cam.pitch)
	local eye = {
		math.sin(cam.yaw) * cp * cam.dist,
		math.sin(cam.pitch) * cam.dist,
		math.cos(cam.yaw) * cp * cam.dist,
	}
	local fwd = { -eye[1] / cam.dist, -eye[2] / cam.dist, -eye[3] / cam.dist }
	local right = { fwd[3], 0, -fwd[1] }
	local rl = math.sqrt(right[1] * right[1] + right[3] * right[3])
	if rl > 1e-6 then right[1], right[3] = right[1] / rl, right[3] / rl end
	local up = {
		fwd[2] * right[3] - fwd[3] * right[2],
		fwd[3] * right[1] - fwd[1] * right[3],
		fwd[1] * right[2] - fwd[2] * right[1],
	}
	return eye, fwd, right, up
end

-- ------------------------------------------------------------ gpu backend
local function buildGpuShader()
	return love.graphics.newShader([[
		// Horizons path tracer. LÖVE 11 translates this to the target GLSL
		// (GLES 3 / WebGL 2 / desktop GL). Loops use constant bounds; unused
		// spheres are parked far away so no dynamic loop condition is needed.
		uniform vec3  uSphPos[6];
		uniform float uSphR[6];
		uniform vec4  uSphCol[6];   // rgb albedo, a emissive
		uniform vec3  uBoxPos;      // ground box center
		uniform vec3  uBoxSize;     // ground box half extents
		uniform vec3  uBoxCol;
		uniform vec3  uLightDir;    // normalized
		uniform float uLightI;
		uniform int   uBounces;     // 1..4
		uniform vec2  uRes;
		uniform vec2  uSeed;
		uniform vec3  uCamPos;
		uniform vec3  uCamFwd;
		uniform vec3  uCamRight;
		uniform vec3  uCamUp;
		uniform float uTanHalfFov;

		float hash(vec2 p) {
			return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
		}

		bool hitSphere(vec3 ro, vec3 rd, vec3 c, float r, inout float tOut, out vec3 nOut) {
			vec3 oc = ro - c;
			float b = dot(oc, rd);
			float cc = dot(oc, oc) - r * r;
			float h = b * b - cc;
			if (h < 0.0) return false;
			float t = -b - sqrt(h);
			if (t < 0.001 || t >= tOut) return false;
			tOut = t;
			nOut = normalize(ro + rd * t - c);
			return true;
		}

		bool hitBox(vec3 ro, vec3 rd, vec3 c, vec3 hsz, inout float tOut, out vec3 nOut) {
			vec3 m = 1.0 / rd;
			vec3 n = m * (ro - c);
			vec3 k = abs(m) * hsz;
			vec3 t1 = -n - k, t2 = -n + k;
			float tN = max(max(t1.x, t1.y), t1.z);
			float tF = min(min(t2.x, t2.y), t2.z);
			if (tN > tF || tF < 0.0) return false;
			float t = tN > 0.001 ? tN : tF;
			if (t < 0.001 || t >= tOut) return false;
			tOut = t;
			vec3 nl = tN > 0.001
				? -sign(rd) * step(t1.yzx, t1.xyz) * step(t1.zxy, t1.xyz)
				:  sign(rd) * step(t2.xyz, t2.yzx) * step(t2.zxy, t2.zxy);
			nOut = normalize(nl);
			return true;
		}

		vec3 shade(vec3 ro, vec3 rd) {
			vec3 throughput = vec3(1.0);
			vec3 acc = vec3(0.0);
			for (int b = 0; b < 4; b++) {
				if (b >= uBounces) break;
				float tHit = 1e8;
				vec3 nHit = vec3(0.0, 1.0, 0.0);
				vec3 colHit = vec3(0.0);
				float emisHit = 0.0;
				for (int i = 0; i < 6; i++) {
					float t = tHit; vec3 n;
					if (hitSphere(ro, rd, uSphPos[i], uSphR[i], t, n)) {
						tHit = t; nHit = n; colHit = uSphCol[i].rgb; emisHit = uSphCol[i].a;
					}
				}
				{
					float t = tHit; vec3 n;
					if (hitBox(ro, rd, uBoxPos, uBoxSize, t, n)) {
						tHit = t; nHit = n; colHit = uBoxCol; emisHit = 0.0;
					}
				}
				if (tHit >= 1e8) { acc += throughput * vec3(0.04, 0.05, 0.08); break; }
				if (emisHit > 0.0) { acc += throughput * colHit * emisHit * 2.0; break; }
				float ndl = max(dot(nHit, uLightDir), 0.0);
				acc += throughput * colHit * uLightI * ndl;
				// cosine-weighted hemisphere bounce (indirect light)
				float u1 = hash(uSeed + vec2(float(b), 1.7));
				float u2 = hash(uSeed + vec2(4.1, float(b) + 2.3));
				float ang = 6.2831853 * u2;
				float s = sqrt(u1);
				vec3 w = nHit;
				vec3 uAxis = abs(w.y) < 0.99 ? vec3(0.0, 1.0, 0.0) : vec3(1.0, 0.0, 0.0);
				vec3 uvec = normalize(cross(uAxis, w));
				vec3 vvec = cross(w, uvec);
				rd = normalize(uvec * cos(ang) * s + vvec * sin(ang) * s + w * sqrt(1.0 - u1));
				ro = ro + rd * tHit;
				throughput *= colHit;
			}
			return acc;
		}

		vec4 effect(vec4 vcolor, Image tex, vec2 texcoord, vec2 screencoord) {
			vec2 uv = (texcoord * uRes - uRes * 0.5) / uRes.y;
			vec3 rd = normalize(uCamFwd + uCamRight * uv.x * uTanHalfFov + uCamUp * uv.y * uTanHalfFov);
			vec3 col = shade(uCamPos, rd);
			return vec4(pow(clamp(col, 0.0, 1.0), vec3(1.0 / 2.2)), 1.0);
		}
	]])
end

-- ------------------------------------------------------------ cpu backend
local function cpuTrace(rw, rh)
	local S = Raytrace.scene
	local eye, fwd, right, up = cameraBasis(S.camera)
	local aspect = rw / rh

	local function sphereHit(ox, oy, oz, dx, dy, dz, s)
		local px, py, pz = ox - s.pos[1], oy - s.pos[2], oz - s.pos[3]
		local b = px * dx + py * dy + pz * dz
		local c = px * px + py * py + pz * pz - s.r * s.r
		local h = b * b - c
		if h < 0 then return nil end
		local t = -b - math.sqrt(h)
		if t <= 0.001 then t = -b + math.sqrt(h) end
		if t <= 0.001 then return nil end
		return t
	end

	local function boxHit(ox, oy, oz, dx, dy, dz, box)
		local o, d, p, sz = { ox, oy, oz }, { dx, dy, dz }, box.pos, box.size
		local tmin, tmax = -1e9, 1e9
		for i = 1, 3 do
			if math.abs(d[i]) < 1e-9 then
				if math.abs(o[i] - p[i]) > sz[i] then return nil end
			else
				local t1 = (p[i] - sz[i] - o[i]) / d[i]
				local t2 = (p[i] + sz[i] - o[i]) / d[i]
				if t1 > t2 then t1, t2 = t2, t1 end
				if t1 > tmin then tmin = t1 end
				if t2 < tmax then tmax = t2 end
				if tmin > tmax then return nil end
			end
		end
		local t = tmin
		if t <= 0.001 then t = tmax end
		if t <= 0.001 then return nil end
		return t
	end

	local image = love.image.newImageData(rw, rh)
	local L = S.light
	local ll = math.sqrt(L.dir[1] ^ 2 + L.dir[2] ^ 2 + L.dir[3] ^ 2) or 1
	local lx, ly, lz = L.dir[1] / ll, L.dir[2] / ll, L.dir[3] / ll
	local bounces = math.max(1, math.min(4, S.bounces or 2))
	local li = L.intensity or 1

	for y = 0, rh - 1 do
		for x = 0, rw - 1 do
			local u = (x / rw - 0.5) * 2 * aspect
			local v = (0.5 - y / rh) * 2
			local dx = fwd[1] + right[1] * u + up[1] * v
			local dy = fwd[2] + right[2] * u + up[2] * v
			local dz = fwd[3] + right[3] * u + up[3] * v
			local dl = math.sqrt(dx * dx + dy * dy + dz * dz) or 1
			dx, dy, dz = dx / dl, dy / dl, dz / dl
			local ox, oy, oz = eye[1], eye[2], eye[3]
			local tr, tg, tb = 0.04, 0.05, 0.08
			local tp = { 1, 1, 1 }
			for _ = 1, bounces do
				local bt, bs, kind = 1e8, nil, nil
				for _, s in ipairs(S.spheres) do
					local t = sphereHit(ox, oy, oz, dx, dy, dz, s)
					if t and t < bt then bt, bs, kind = t, s, 's' end
				end
				for _, bx in ipairs(S.boxes) do
					local t = boxHit(ox, oy, oz, dx, dy, dz, bx)
					if t and t < bt then bt, bs, kind = t, bx, 'b' end
				end
				if not bs then break end
				local hx, hy, hz = ox + dx * bt, oy + dy * bt, oz + dz * bt
				local col, emis
				local nx, ny, nz
				if kind == 's' then
					col, emis = bs.color, bs.emissive or 0
					nx, ny, nz = hx - bs.pos[1], hy - bs.pos[2], hz - bs.pos[3]
					local nl = math.sqrt(nx * nx + ny * ny + nz * nz) or 1
					nx, ny, nz = nx / nl, ny / nl, nz / nl
				else
					col, emis = bs.color, 0
					nx, ny, nz = 0, 1, 0
				end
				if emis > 0 then
					tr = tr + tp[1] * col[1] * emis * 2
					tg = tg + tp[2] * col[2] * emis * 2
					tb = tb + tp[3] * col[3] * emis * 2
					break
				end
				-- shadow ray toward the light
				local sx, sy, sz = hx + nx * 0.002, hy + ny * 0.002, hz + nz * 0.002
				local shadowed = false
				for _, s2 in ipairs(S.spheres) do
					if (s2.emissive or 0) == 0 and sphereHit(sx, sy, sz, lx, ly, lz, s2) then
						shadowed = true
						break
					end
				end
				local ndl = math.max(nx * lx + ny * ly + nz * lz, 0)
				if not shadowed then
					tr = tr + tp[1] * col[1] * li * ndl
					tg = tg + tp[2] * col[2] * li * ndl
					tb = tb + tp[3] * col[3] * li * ndl
				end
				-- specular-ish bounce: reflect ray around normal
				local ddotn = dx * nx + dy * ny + dz * nz
				dx, dy, dz = 2 * ddotn * nx - dx, 2 * ddotn * ny - dy, 2 * ddotn * nz - dz
				ox, oy, oz = sx, sy, sz
				tp[1], tp[2], tp[3] = tp[1] * col[1], tp[2] * col[2], tp[3] * col[3]
			end
			image:setPixel(x, y, math.min(tr, 1), math.min(tg, 1), math.min(tb, 1), 1)
		end
	end
	return image
end

-- ------------------------------------------------------------- public api
local cpuCanvas, cpuW, cpuH, lastW, lastH = nil, nil, nil, 0, 0

function Raytrace.start()
	Raytrace.frames = 0
	Raytrace.backend = nil
	Raytrace.error = nil
	local ok, sh = pcall(buildGpuShader)
	if ok then
		Raytrace.shader = sh
		Raytrace.backend = 'gpu'
	else
		Raytrace.shader = nil
		Raytrace.error = tostring(sh)
		Raytrace.backend = 'cpu'
	end
end

function Raytrace.stop()
	Raytrace.shader = nil
	Raytrace.backend = nil
end

function Raytrace.update(dt, camera)
	local S = Raytrace.scene
	if camera then
		S.camera.yaw = camera.yaw or S.camera.yaw
		S.camera.pitch = camera.pitch or S.camera.pitch
		S.camera.dist = camera.dist or S.camera.dist
	end
	Raytrace.frames = Raytrace.frames + 1
end

function Raytrace.draw()
	if Raytrace.backend == nil then Raytrace.start() end
	local w, h = love.graphics.getDimensions()
	local S = Raytrace.scene

	if Raytrace.backend == 'gpu' then
		local sh = Raytrace.shader
		local cam = S.camera
		local eye, fwd, right, up = cameraBasis(cam)

		-- sphere uniform arrays (pad to 6; park unused far away with tiny radius)
		local posArr, radArr, colArr = {}, {}, {}
		for i = 1, MAX_SPHERES do
			local s = S.spheres[i]
			if s then
				posArr[i] = { s.pos[1], s.pos[2], s.pos[3] }
				radArr[i] = s.r
				colArr[i] = { s.color[1], s.color[2], s.color[3], s.emissive or 0 }
			else
				posArr[i] = { 1e4, -1e4, 1e4 }
				radArr[i] = 0.001
				colArr[i] = { 0, 0, 0, 0 }
			end
		end
		local box = S.boxes[1]
			or { pos = { 0, -2, 0 }, size = { 6, 0.1, 6 }, color = { 0.3, 0.3, 0.34 } }
		local L = S.light
		local ll = math.sqrt(L.dir[1] ^ 2 + L.dir[2] ^ 2 + L.dir[3] ^ 2) or 1

		love.graphics.setShader(sh)
		sh:send('uSphPos', unpack(posArr))
		sh:send('uSphR', unpack(radArr))
		sh:send('uSphCol', unpack(colArr))
		sh:send('uBoxPos', box.pos[1], box.pos[2], box.pos[3])
		sh:send('uBoxSize', box.size[1], box.size[2], box.size[3])
		sh:send('uBoxCol', box.color[1], box.color[2], box.color[3])
		sh:send('uLightDir', L.dir[1] / ll, L.dir[2] / ll, L.dir[3] / ll)
		sh:send('uLightI', L.intensity or 1)
		sh:send('uBounces', math.max(1, math.min(4, S.bounces or 2)))
		sh:send('uRes', w, h)
		sh:send('uSeed', love.math.random(), love.math.random())
		sh:send('uCamPos', eye[1], eye[2], eye[3])
		sh:send('uCamFwd', fwd[1], fwd[2], fwd[3])
		sh:send('uCamRight', right[1], right[2], right[3])
		sh:send('uCamUp', up[1], up[2], up[3])
		sh:send('uTanHalfFov', math.tan(math.rad(60) * 0.5))
		love.graphics.rectangle('fill', 0, 0, w, h)
		love.graphics.setShader()
	else
		-- CPU fallback: trace at reduced resolution, redrawn periodically
		if not cpuCanvas or lastW ~= w or lastH ~= h then
			lastW, lastH = w, h
			cpuCanvas = love.graphics.newCanvas(w, h)
			Raytrace.frames = 0
		end
		if Raytrace.frames % 30 == 1 then
			local rw = math.max(80, math.floor(w * 0.4))
			local rh = math.max(60, math.floor(h * 0.4))
			local ok, img = pcall(cpuTrace, rw, rh)
			if ok and img then
				local t = love.graphics.newImage(img)
				cpuCanvas:renderTo(function()
					love.graphics.clear()
					love.graphics.draw(t, 0, 0, 0, w / rw, h / rh)
				end)
			end
		end
		if cpuCanvas then love.graphics.draw(cpuCanvas, 0, 0) end
	end
end

return Raytrace
