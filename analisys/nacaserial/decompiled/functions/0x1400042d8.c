// rea decompile_all
// name: downloadDigiRoms[abi:cxx11]
// address: 0x1400042d8
// body: available
// range: 0x1400042d8-0x1400044f3 inclusive
// range: 0x140004553-0x140004562 inclusive
// non_contiguous: true
// provider: Ghidra 12.1.4 (ghidra)
// analysis_profile: 9243810d1cfdf8e0943d40cca798804e568fe6a54e11415ffbc5ac67c76b80c0
// limitations: The session serves operations only after Ghidra reports default auto-analysis complete; incomplete analysis does not expose partial results.; Ghidra Program checkpoint mode is disabled: closing discards metadata edits; original executable bytes are unchanged. For stock ELF/PE/Mach-O on Linux/macOS, set REA_GHIDRA_CHECKPOINT_DIR to a private absolute directory before starting REA (restart MCP after changing its startup environment).; Cancelling an active Ghidra request terminates its ephemeral database and discards session annotations. The selected target remains open; the next provider query imports the original artifact again.; Default-space addresses use lowercase 0x-prefixed hexadecimal; other address spaces use <percent-encoded-space>:0x<hex>.; Ghidra Listing reports a terminal call at 0x14000443a to 0x14104ef40 __cxa_throw (external=false, thunk=false, hasNoReturn=true); fallthrough is excluded by Ghidra's flow model. This records Ghidra's FunctionManager flag, not an independent verification that the callee cannot return.; Ghidra Listing reports a terminal call at 0x1400044ef to 0x14104ef40 __cxa_throw (external=false, thunk=false, hasNoReturn=true); fallthrough is excluded by Ghidra's flow model. This records Ghidra's FunctionManager flag, not an independent verification that the callee cannot return.; Windows Ghidra P0 accepts native x86, x86-64, ARMNT (Thumb-2) and ARM64 PE applications and DLLs, DOS MZ images, and explicitly selected raw 6502 images; managed, hostile, sensitive, and mutable-path targets are unsupported.; The Windows bridge uses authenticated IPv4 loopback because Node path-based IPC does not expose Java AF_UNIX sockets; the endpoint file contains no bearer token.; Windows sessions require the matching packaged Windows x64 native addon, local NTFS/ReFS targets and runtimes, and Windows 10 or later. Native handles enforce path admission, private DACLs, and Job Object ownership automatically.; Pseudocode is Ghidra decompiler output, not original source and not text-equivalent to Hopper output.; External functions and functions without an analyzable body return null; other decompiler failures remain explicit.
// pseudocode: provider-specific; not original source


/* WARNING: Unknown calling convention -- yet parameter storage is locked */
/* downloadDigiRoms[abi:cxx11]() */

basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
* downloadDigiRoms_abi_cxx11_(void)

{
  char cVar1;
  runtime_error *prVar2;
  basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
  *in_RCX;
  string local_b8 [32];
  undefined8 local_98;
  undefined8 local_90;
  undefined8 local_88;
  undefined5 local_80;
  undefined3 uStack_7b;
  undefined5 uStack_78;
  undefined8 local_73;
  basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
  local_68 [16];
  basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
  local_58 [16];
  string local_48 [36];
  int local_24;
  undefined8 local_20;
  
  nlohmann::json_abi_v3_12_0::
  basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
  ::basic_json((_func_decltype_nullptr *)in_RCX);
  cVar1 = isDigiRomFileAvailable();
  if (cVar1 == '\0') {
    local_20 = curl_easy_init();
    std::__cxx11::string::string(local_b8);
    local_98 = 0x2f2f3a7370747468;
    local_90 = 0x747461622e77656e;
    local_88 = 0x746163616e2e656c;
    local_80 = 0x652e686365;
    uStack_7b = 0x642f73;
    uStack_78 = 0x6f72696769;
    local_73 = 0x6e6f736a2e736d;
    curl_easy_setopt(local_20,0x2712,&local_98);
    curl_easy_setopt(local_20,0x4e2b,downloadCallback);
    curl_easy_setopt(local_20,0x2711,local_b8);
    local_24 = curl_easy_perform(local_20);
    if (local_24 != 0) {
      prVar2 = (runtime_error *)__cxa_allocate_exception(0x10);
      std::runtime_error::runtime_error
                (prVar2,
                 "Failed fetching DigiROMs from NacaBattle. You may use a local digiroms.json file."
                );
                    /* WARNING: Subroutine does not return */
      __cxa_throw(prVar2,&std::runtime_error::typeinfo,std::runtime_error::~runtime_error);
    }
    curl_easy_cleanup(local_20);
    std::__cxx11::string::string(local_48,local_b8);
    parseDigiRomJson(local_58,local_48);
    nlohmann::json_abi_v3_12_0::
    basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
    ::operator=(in_RCX,local_58);
    nlohmann::json_abi_v3_12_0::
    basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
    ::~basic_json(local_58);
    std::__cxx11::string::~string(local_48);
    std::__cxx11::string::~string(local_b8);
  }
  else {
    fetchDigiRomsFromFile_abi_cxx11_();
    nlohmann::json_abi_v3_12_0::
    basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
    ::operator=(in_RCX,local_68);
    nlohmann::json_abi_v3_12_0::
    basic_json<std::map,std::vector,std::__cxx11::string,bool,long_long,unsigned_long_long,double,std::allocator,nlohmann::json_abi_v3_12_0::adl_serializer,std::vector<unsigned_char,std::allocator<unsigned_char>>,void>
    ::~basic_json(local_68);
  }
  cVar1 = validateDigiRom((basic_json *)in_RCX);
  if (cVar1 == '\0') {
    prVar2 = (runtime_error *)__cxa_allocate_exception(0x10);
    std::runtime_error::runtime_error(prVar2,"Failed loading DigiROMs.");
                    /* WARNING: Subroutine does not return */
    __cxa_throw(prVar2,&std::runtime_error::typeinfo,std::runtime_error::~runtime_error);
  }
  return in_RCX;
}

