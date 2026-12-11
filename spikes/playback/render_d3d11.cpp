// Isolated probe of libmpv rendering into an application-owned D3D11 texture.
#include <windows.h>
#include <d3d11.h>
#include <wrl/client.h>
#include <mpv/client.h>
#include <mpv/render.h>
#include <mpv/render_d3d11.h>

#include <cstdio>
#include <memory>
#include <stdexcept>
#include <string>

using Microsoft::WRL::ComPtr;

template <typename Function>
Function load(HMODULE dll, const char* name) {
    auto address = GetProcAddress(dll, name);
    if (!address)
        throw std::runtime_error(name);
    return reinterpret_cast<Function>(address);
}

void check(bool success, const char* operation) {
    if (!success)
        throw std::runtime_error(operation);
}

std::string utf8(const wchar_t* text) {
    int size = WideCharToMultiByte(CP_UTF8, 0, text, -1, nullptr, 0, nullptr, nullptr);
    check(size > 0, "Unicode conversion size");
    std::string result(size, '\0');
    check(WideCharToMultiByte(CP_UTF8, 0, text, -1, result.data(), size, nullptr, nullptr) > 0,
          "Unicode conversion");
    result.pop_back();
    return result;
}

int wmain(int argc, wchar_t** argv) try {
    if (argc != 3)
        throw std::runtime_error("Usage: render_d3d11.exe <libmpv-2.dll> <synthetic-media>");
    HMODULE dll = LoadLibraryExW(argv[1], nullptr, LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR | LOAD_LIBRARY_SEARCH_DEFAULT_DIRS);
    check(dll != nullptr, "LoadLibraryExW");

    auto create = load<decltype(&mpv_create)>(dll, "mpv_create");
    auto destroy = load<decltype(&mpv_terminate_destroy)>(dll, "mpv_terminate_destroy");
    auto set = load<decltype(&mpv_set_option_string)>(dll, "mpv_set_option_string");
    auto init = load<decltype(&mpv_initialize)>(dll, "mpv_initialize");
    auto command = load<decltype(&mpv_command)>(dll, "mpv_command");
    auto context_create = load<decltype(&mpv_render_context_create)>(dll, "mpv_render_context_create");
    auto context_free = load<decltype(&mpv_render_context_free)>(dll, "mpv_render_context_free");
    auto render = load<decltype(&mpv_render_context_render)>(dll, "mpv_render_context_render");
    auto get_property = load<decltype(&mpv_get_property_string)>(dll, "mpv_get_property_string");
    auto free_property = load<decltype(&mpv_free)>(dll, "mpv_free");

    ComPtr<ID3D11Device> device;
    ComPtr<ID3D11DeviceContext> immediate;
    check(SUCCEEDED(D3D11CreateDevice(nullptr, D3D_DRIVER_TYPE_HARDWARE, nullptr,
          D3D11_CREATE_DEVICE_BGRA_SUPPORT, nullptr, 0, D3D11_SDK_VERSION, &device, nullptr, &immediate)),
          "D3D11CreateDevice");
    D3D11_TEXTURE2D_DESC description{};
    description.Width = 640;
    description.Height = 360;
    description.MipLevels = description.ArraySize = description.SampleDesc.Count = 1;
    description.Format = DXGI_FORMAT_B8G8R8A8_UNORM;
    description.Usage = D3D11_USAGE_DEFAULT;
    description.BindFlags = D3D11_BIND_RENDER_TARGET;
    ComPtr<ID3D11Texture2D> target, staging;
    check(SUCCEEDED(device->CreateTexture2D(&description, nullptr, &target)), "Create render target");
    description.Usage = D3D11_USAGE_STAGING;
    description.BindFlags = 0;
    description.CPUAccessFlags = D3D11_CPU_ACCESS_READ;
    check(SUCCEEDED(device->CreateTexture2D(&description, nullptr, &staging)), "Create readback texture");

    std::unique_ptr<mpv_handle, decltype(destroy)> player(create(), destroy);
    check(player != nullptr, "mpv_create");
    check(set(player.get(), "config", "no") >= 0, "config");
    check(set(player.get(), "load-scripts", "no") >= 0, "load-scripts");
    check(set(player.get(), "vo", "libmpv") >= 0, "vo");
    check(set(player.get(), "ao", "null") >= 0, "ao");
    check(set(player.get(), "hwdec", "d3d11va") >= 0, "hwdec");
    check(init(player.get()) >= 0, "mpv_initialize");
    mpv_d3d11_init_params d3d11{device.Get()};
    char api[] = MPV_RENDER_API_TYPE_D3D11;
    mpv_render_param parameters[] = {
        {MPV_RENDER_PARAM_API_TYPE, api},
        {MPV_RENDER_PARAM_D3D11_INIT_PARAMS, &d3d11},
        {MPV_RENDER_PARAM_INVALID, nullptr},
    };
    mpv_render_context* raw = nullptr;
    check(context_create(&raw, player.get(), parameters) >= 0, "mpv_render_context_create (D3D11)");
    std::unique_ptr<mpv_render_context, decltype(context_free)> context(raw, context_free);
    const std::string media = utf8(argv[2]);
    const char* args[] = {"loadfile", media.c_str(), nullptr};
    check(command(player.get(), args) >= 0, "loadfile");
    mpv_d3d11_fbo frame{target.Get()};
    int block = 0;
    mpv_render_param render_params[] = {
        {MPV_RENDER_PARAM_D3D11_FBO, &frame},
        {MPV_RENDER_PARAM_BLOCK_FOR_TARGET_TIME, &block},
        {MPV_RENDER_PARAM_INVALID, nullptr},
    };
    auto deadline = GetTickCount64() + 10000;
    while (GetTickCount64() < deadline) {
        check(render(context.get(), render_params) >= 0, "mpv_render_context_render");
        immediate->CopyResource(staging.Get(), target.Get());
        D3D11_MAPPED_SUBRESOURCE texture{};
        check(SUCCEEDED(immediate->Map(staging.Get(), 0, D3D11_MAP_READ, 0, &texture)), "Map render output");
        auto pixels = static_cast<const unsigned char*>(texture.pData);
        const auto* left = pixels + texture.RowPitch * 100 + 50 * 4;
        const auto* right = pixels + texture.RowPitch * 100 + 500 * 4;
        bool different = left[0] != right[0] || left[1] != right[1] || left[2] != right[2];
        immediate->Unmap(staging.Get(), 0);
        if (different) {
            std::unique_ptr<char, decltype(free_property)> decoder(get_property(player.get(), "hwdec-current"), free_property);
            std::printf("D3D11 texture has distinct video pixels; hardware decoder: %s\n", decoder ? decoder.get() : "unknown");
            return 0;
        }
        Sleep(25);
    }
    throw std::runtime_error("Timed out waiting for nonuniform video output");
} catch (const std::exception& error) {
    std::fprintf(stderr, "%s\n", error.what());
    return 1;
}
