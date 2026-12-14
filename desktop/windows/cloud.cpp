// DiskGram Cloud Files bridge. The parent sends the session endpoint over stdin.
// File identities never contain credentials. Every fetch goes through the live app.
#define NOMINMAX
#define _WIN32_WINNT 0x0A00
#include <windows.h>
#include <cfapi.h>
#include <winrt/Windows.Foundation.Collections.h>
#include <winrt/Windows.Storage.Provider.h>
#include <winrt/Windows.Security.Cryptography.h>
#include <sddl.h>
#include <shlobj.h>
#include <thumbcache.h>
#include <winhttp.h>
#include <filesystem>
#include <iostream>
#include <sstream>
#include <vector>
#include <algorithm>
#include <string>
namespace fs = std::filesystem;
using namespace std;

struct Http {
    HINTERNET h;
    ~Http() { if (h) WinHttpCloseHandle(h); }
};
static INTERNET_PORT port;
static wstring basePath;
static bool keyValid(const string& key) {
    return key.size()==64 && key.find_first_not_of("0123456789abcdef")==string::npos;
}
static HRESULT transfer(const CF_CALLBACK_INFO* info, LONGLONG start, LONGLONG length, void* data) {
    CF_OPERATION_INFO op{};
    op.StructSize = sizeof(op);
    op.Type = CF_OPERATION_TYPE_TRANSFER_DATA;
    op.ConnectionKey = info->ConnectionKey;
    op.TransferKey = info->TransferKey;
    op.RequestKey = info->RequestKey;
    CF_OPERATION_PARAMETERS params{};
    params.ParamSize = offsetof(CF_OPERATION_PARAMETERS,TransferData)+sizeof(params.TransferData);
    params.TransferData.Buffer = data;
    params.TransferData.CompletionStatus = data ? 0 : static_cast<NTSTATUS>(0xC000CF01);
    params.TransferData.Offset.QuadPart = start;
    params.TransferData.Length.QuadPart = length;
    return CfExecute(&op, &params);
}
static void CALLBACK fetch(const CF_CALLBACK_INFO* info, const CF_CALLBACK_PARAMETERS* args) noexcept {
    auto start = args->FetchData.RequiredFileOffset.QuadPart;
    auto left = args->FetchData.RequiredLength.QuadPart;
    try {
        string key(static_cast<const char*>(info->FileIdentity),info->FileIdentityLength);
        if (!keyValid(key)) throw 1;
        Http session{WinHttpOpen(L"DiskGram",WINHTTP_ACCESS_TYPE_NO_PROXY,nullptr,nullptr,0)};
        WinHttpSetTimeouts(session.h,3000,3000,15000,45000);
        Http conn{WinHttpConnect(session.h,L"127.0.0.1",port,0)};
        const auto path = basePath + wstring(key.begin(),key.end());
        Http req{WinHttpOpenRequest(conn.h,L"GET",path.c_str(),nullptr,nullptr,nullptr,0)};
        DWORD noRedirect = WINHTTP_DISABLE_REDIRECTS;
        if (!WinHttpSetOption(req.h,WINHTTP_OPTION_DISABLE_FEATURE,&noRedirect,sizeof(noRedirect))) throw 1;
        const auto range = L"Range: bytes=" + to_wstring(start) + L"-" + to_wstring(start+left-1);
        if (!WinHttpSendRequest(req.h,range.c_str(),-1,nullptr,0,0,0) || !WinHttpReceiveResponse(req.h,nullptr)) throw 1;
        DWORD code=0, n=sizeof(code);
        if (!WinHttpQueryHeaders(req.h,WINHTTP_QUERY_STATUS_CODE|WINHTTP_QUERY_FLAG_NUMBER,nullptr,&code,&n,nullptr) || code!=206) throw 1;
        vector<char> buf(512*1024);
        while (left>0) {
            DWORD count=static_cast<DWORD>(min<LONGLONG>(left,buf.size()));
            for (DWORD have=0;have<count;have+=n) {
                if (!WinHttpReadData(req.h,buf.data()+have,count-have,&n) || !n) throw 1;
            }
            if (FAILED(transfer(info,start,count,buf.data()))) return;
            start+=count;
            left-=count;
        }
    } catch (...) { transfer(info,start,left,nullptr); }
}

static HRESULT manage(const fs::path& full, const string& action) {
    if (action=="LIST") return S_OK;
    HANDLE h;
    auto hr=CfOpenFileWithOplock(full.c_str(),action=="FREE" ? CF_OPEN_FILE_FLAG_EXCLUSIVE : CF_OPEN_FILE_FLAG_NONE,&h);
    if (FAILED(hr)) return hr;
    LARGE_INTEGER zero{}, end{};
    end.QuadPart=CF_EOF;
    if (action=="PIN") {
        ULARGE_INTEGER freeBytes{};
        WIN32_FILE_ATTRIBUTE_DATA attrs{};
        if (!GetDiskFreeSpaceExW(full.parent_path().c_str(),&freeBytes,nullptr,nullptr) ||
            !GetFileAttributesExW(full.c_str(),GetFileExInfoStandard,&attrs) ||
            freeBytes.QuadPart < ((ULONGLONG(attrs.nFileSizeHigh)<<32)|attrs.nFileSizeLow) + 536870912ULL) {
            CfCloseHandle(h);
            return HRESULT_FROM_WIN32(ERROR_DISK_FULL);
        }
        hr=CfSetPinState(h,CF_PIN_STATE_PINNED,CF_SET_PIN_FLAG_NONE,nullptr);
        if (SUCCEEDED(hr)) hr=CfHydratePlaceholder(h,zero,end,CF_HYDRATE_FLAG_NONE,nullptr);
    } else {
        hr=CfSetPinState(h,CF_PIN_STATE_UNPINNED,CF_SET_PIN_FLAG_NONE,nullptr);
        if (SUCCEEDED(hr)) hr=CfDehydratePlaceholder(h,zero,end,CF_DEHYDRATE_FLAG_NONE,nullptr);
    }
    CfCloseHandle(h);
    if (SUCCEEDED(hr)) SHChangeNotify(SHCNE_UPDATEITEM,SHCNF_PATHW,full.c_str(),nullptr);
    return hr;
}

static HRESULT add(const fs::path& root, const string& line, const string& action) {
    string key, path;
    LONGLONG size=0, timestamp=0;
    istringstream in(line);
    if (!(in>>key>>size>>timestamp) || size<0 || !keyValid(key) || in.get()!=' ') return E_INVALIDARG;
    getline(in,path);
    fs::path relative=fs::u8path(path);
    if (relative.empty() || relative.has_root_path()) return E_INVALIDARG;
    auto dir=root;
    for (const auto& part:relative.parent_path()) {
        auto name=part.wstring();
        if (name.empty() || name.back()=='.' || name.back()==' ' || name.find(':')!=wstring::npos) return E_INVALIDARG;
        dir/=part;
        if (!CreateDirectoryW(dir.c_str(),nullptr) && GetLastError()!=ERROR_ALREADY_EXISTS) return HRESULT_FROM_WIN32(GetLastError());
        auto attrs=GetFileAttributesW(dir.c_str());
        if (attrs==INVALID_FILE_ATTRIBUTES || !(attrs&FILE_ATTRIBUTE_DIRECTORY) || (attrs&FILE_ATTRIBUTE_REPARSE_POINT)) return E_ACCESSDENIED;
    }
    auto name=relative.filename().wstring();
    if (name.empty() || name.back()=='.' || name.back()==' ' || name.find(':')!=wstring::npos) return E_INVALIDARG;
    const auto full=dir/name;
    if (GetFileAttributesW(full.c_str())!=INVALID_FILE_ATTRIBUTES) {
        HANDLE h=CreateFileW(full.c_str(),FILE_READ_ATTRIBUTES,FILE_SHARE_READ|FILE_SHARE_WRITE|FILE_SHARE_DELETE,
            nullptr,OPEN_EXISTING,FILE_FLAG_OPEN_REPARSE_POINT,nullptr);
        if (h==INVALID_HANDLE_VALUE) return HRESULT_FROM_WIN32(GetLastError());
        alignas(8) BYTE data[8192]{};
        auto hr=CfGetPlaceholderInfo(h,CF_PLACEHOLDER_INFO_BASIC,data,sizeof(data),nullptr);
        CloseHandle(h);
        auto info=reinterpret_cast<CF_PLACEHOLDER_BASIC_INFO*>(data);
        if (SUCCEEDED(hr) && info->FileIdentityLength==key.size() &&
            !memcmp(info->FileIdentity,key.data(),key.size())) {
            if (action=="PIN" && info->PinState==CF_PIN_STATE_PINNED &&
                !(GetFileAttributesW(full.c_str()) & (FILE_ATTRIBUTE_OFFLINE | FILE_ATTRIBUTE_RECALL_ON_DATA_ACCESS))) return S_OK;
            return manage(full,action);
        }
        // Never overwrite user edits or a conflicting file.
        return HRESULT_FROM_WIN32(ERROR_FILE_EXISTS);
    }
    CF_PLACEHOLDER_CREATE_INFO ph{};
    ph.RelativeFileName=name.c_str();
    ph.FsMetadata.FileSize.QuadPart=size;
    ph.FsMetadata.BasicInfo.FileAttributes=FILE_ATTRIBUTE_READONLY;
    auto& b=ph.FsMetadata.BasicInfo;
    b.LastWriteTime.QuadPart=116444736000000000LL + max<LONGLONG>(0,timestamp)*10000LL;
    b.CreationTime=b.LastAccessTime=b.ChangeTime=b.LastWriteTime;
    ph.FileIdentity=key.data();
    ph.FileIdentityLength=static_cast<DWORD>(key.size());
    ph.Flags=CF_PLACEHOLDER_CREATE_FLAG_MARK_IN_SYNC;
    auto hr=CfCreatePlaceholders(dir.c_str(),&ph,1,CF_CREATE_FLAG_NONE,nullptr);
    return FAILED(hr) ? hr : manage(full,action);
}

static bool shellRegister(const fs::path& root,const string& identity,bool remove) try {
    using namespace winrt::Windows::Storage;
    using namespace winrt::Windows::Storage::Provider;
    using namespace winrt::Windows::Security::Cryptography;
    winrt::init_apartment();
    HANDLE token;
    if (!OpenProcessToken(GetCurrentProcess(),TOKEN_QUERY,&token)) return false;
    alignas(8) BYTE data[2048];
    DWORD size=0;
    auto ok=GetTokenInformation(token,TokenUser,data,sizeof(data),&size);
    CloseHandle(token);
    LPWSTR sid=nullptr;
    if (!ok || !ConvertSidToStringSidW(reinterpret_cast<TOKEN_USER*>(data)->User.Sid,&sid)) return false;
    wstring id=wstring(L"DiskGram!")+sid+L"!"+wstring(identity.begin(),identity.end());
    LocalFree(sid);
    if (remove) {
        StorageProviderSyncRootManager::Unregister(id);
        return true;
    }
    StorageProviderSyncRootInfo info;
    info.Id(id);
    info.Path(StorageFolder::GetFolderFromPathAsync(root.wstring()).get());
    info.Context(CryptographicBuffer::ConvertStringToBinary(winrt::to_hstring(identity),BinaryStringEncoding::Utf8));
    info.DisplayNameResource(L"DiskGram · "+root.filename().wstring());
    wchar_t exe[MAX_PATH]{};
    GetModuleFileNameW(nullptr,exe,MAX_PATH);
    auto icon=fs::path(exe).parent_path().parent_path().parent_path().parent_path()/L"DiskGram.exe";
    wchar_t sys[MAX_PATH]{};
    GetSystemDirectoryW(sys,MAX_PATH);
    info.IconResource(fs::exists(icon)?icon.wstring()+L",0":wstring(sys)+L"\\shell32.dll,3");
    info.Version(L"3.1.0");
    info.AllowPinning(true);
    info.HydrationPolicy(StorageProviderHydrationPolicy::Partial);
    info.PopulationPolicy(StorageProviderPopulationPolicy::AlwaysFull);
    info.InSyncPolicy(StorageProviderInSyncPolicy::FileLastWriteTime);
    info.ShowSiblingsAsGroup(false);
    StorageProviderSyncRootManager::Register(info);
    return true;
} catch(const winrt::hresult_error& e) { cerr<<"SHELL_ERROR "<<hex<<e.code().value<<endl; return false; }

static HRESULT registerRoot(const fs::path& root, const string& identity) {
    if (!keyValid(identity) || !root.is_absolute() || (GetFileAttributesW(root.c_str())&FILE_ATTRIBUTE_REPARSE_POINT)) return E_INVALIDARG;
    alignas(8) BYTE data[8192]{};
    auto hr=CfGetSyncRootInfoByPath(root.c_str(),CF_SYNC_ROOT_INFO_STANDARD,data,sizeof(data),nullptr);
    if (SUCCEEDED(hr)) {
        auto current=reinterpret_cast<CF_SYNC_ROOT_STANDARD_INFO*>(data);
        return current->SyncRootIdentityLength==identity.size() &&
            !memcmp(current->SyncRootIdentity,identity.data(),identity.size()) ? (shellRegister(root,identity,false), S_FALSE) : E_ACCESSDENIED;
    }
    if (!fs::is_empty(root)) return HRESULT_FROM_WIN32(ERROR_DIR_NOT_EMPTY);
    if (shellRegister(root,identity,false)) return S_OK;
    CF_SYNC_REGISTRATION reg{};
    reg.StructSize=sizeof(reg);
    reg.ProviderName=L"DiskGram";
    reg.ProviderVersion=L"3.1";
    reg.ProviderId={0x07adc879,0x8783,0x45bc,{0x91,0x2d,0x48,0xa1,0xa8,0x52,0xf0,0x12}};
    reg.SyncRootIdentity=identity.data();
    reg.SyncRootIdentityLength=static_cast<DWORD>(identity.size());
    CF_SYNC_POLICIES policies{};
    policies.StructSize=sizeof(policies);
    policies.Hydration.Primary=CF_HYDRATION_POLICY_PARTIAL;
    policies.Population.Primary=CF_POPULATION_POLICY_ALWAYS_FULL;
    policies.InSync=CF_INSYNC_POLICY_TRACK_FILE_LAST_WRITE_TIME;
    return CfRegisterSyncRoot(root.c_str(),&reg,&policies,CF_REGISTER_FLAG_NONE);
}
int wmain(int argc, wchar_t** argv) try {
    if (argc==4) {
        const wstring verb=argv[1], expected=argv[2];
        const fs::path target(argv[3]);
        alignas(8) BYTE data[8192]{};
        if (!target.is_absolute() || expected.size()!=64 ||
            FAILED(CfGetSyncRootInfoByPath(target.c_str(),CF_SYNC_ROOT_INFO_STANDARD,data,sizeof(data),nullptr))) return 7;
        auto sync=reinterpret_cast<CF_SYNC_ROOT_STANDARD_INFO*>(data);
        string id(expected.begin(),expected.end());
        if (sync->SyncRootIdentityLength!=id.size() || memcmp(sync->SyncRootIdentity,id.data(),id.size())) return 8;
        auto attrs=GetFileAttributesW(target.c_str());
        if (attrs==INVALID_FILE_ATTRIBUTES || (attrs&FILE_ATTRIBUTE_DIRECTORY)) return 9;
        if (verb==L"THUMB") {
            winrt::init_apartment();
            winrt::com_ptr<IShellItem> item;
            winrt::com_ptr<IThumbnailCache> cache;
            winrt::com_ptr<ISharedBitmap> image;
            if (FAILED(SHCreateItemFromParsingName(target.c_str(),nullptr,IID_PPV_ARGS(item.put()))) ||
                FAILED(CoCreateInstance(CLSID_LocalThumbnailCache,nullptr,CLSCTX_INPROC_SERVER,IID_PPV_ARGS(cache.put()))) ||
                FAILED(cache->GetThumbnail(item.get(),256,WTS_EXTRACT,image.put(),nullptr,nullptr))) return 12;
            SHChangeNotify(SHCNE_UPDATEITEM,SHCNF_PATHW,target.c_str(),nullptr);
            return 0;
        }
        if (verb==L"STATUS") {
            auto status=(attrs&FILE_ATTRIBUTE_PINNED) ? L"Fixado para acesso offline" :
                (attrs&(FILE_ATTRIBUTE_OFFLINE|FILE_ATTRIBUTE_RECALL_ON_DATA_ACCESS)) ? L"Sob demanda" : L"Disponível localmente";
            MessageBoxW(nullptr,status,L"DiskGram",MB_OK|MB_ICONINFORMATION);
            return 0;
        }
        if (verb!=L"PIN" && verb!=L"FREE") return 10;
        if (FAILED(manage(target,verb==L"PIN"?"PIN":"FREE"))) {
            MessageBoxW(nullptr,L"Não foi possível atualizar o arquivo. Verifique a conexão e o espaço livre.",L"DiskGram",MB_OK|MB_ICONWARNING);
            return 11;
        }
        return 0;
    }
    if (argc!=2) return 2;
    fs::path root=fs::path(argv[1]).make_preferred();
    string id,path,line;
    if (!(cin>>id>>port>>path) || !port || path.empty() || path.front()!='/') return 3;
    getline(cin,line);
    basePath=wstring(path.begin(),path.end());
    auto hr=registerRoot(root,id);
    CF_CALLBACK_REGISTRATION callbacks[]={{CF_CALLBACK_TYPE_FETCH_DATA,fetch},CF_CALLBACK_REGISTRATION_END};
    CF_CONNECTION_KEY connection{};
    if (SUCCEEDED(hr)) hr=CfConnectSyncRoot(root.c_str(),callbacks,nullptr,CF_CONNECT_FLAG_NONE,&connection);
    if (FAILED(hr)) { cout<<"ERROR "<<hex<<hr<<endl; return 4; }
    cout<<"READY"<<endl;
    string action="LIST";
    bool detach=false;
    int conflicts=0;
    while (getline(cin,line)) {
        if (line=="END") { cout<<"DONE "<<conflicts<<endl; conflicts=0; }
        else if (line=="QUIT") break;
        else if (line=="DETACH" && fs::is_empty(root)) { detach=true; break; }
        else if (line=="LIST" || line=="FREE" || line=="PIN") action=line;
        else if (FAILED(add(root,line,action))) ++conflicts;
    }
    CfDisconnectSyncRoot(connection);
    if (detach && !shellRegister(root,id,true) && FAILED(CfUnregisterSyncRoot(root.c_str()))) return 6;
    return 0;
} catch (...) { return 5; }
