// rea decompile_all
// name: SerialWorker::processReceivedBuffer
// address: 0x140003d30
// body: available
// range: 0x140003d30-0x140003e54 inclusive
// range: 0x140003e81-0x140003e87 inclusive
// non_contiguous: true
// provider: Ghidra 12.1.4 (ghidra)
// analysis_profile: 9243810d1cfdf8e0943d40cca798804e568fe6a54e11415ffbc5ac67c76b80c0
// limitations: The session serves operations only after Ghidra reports default auto-analysis complete; incomplete analysis does not expose partial results.; Ghidra Program checkpoint mode is disabled: closing discards metadata edits; original executable bytes are unchanged. For stock ELF/PE/Mach-O on Linux/macOS, set REA_GHIDRA_CHECKPOINT_DIR to a private absolute directory before starting REA (restart MCP after changing its startup environment).; Cancelling an active Ghidra request terminates its ephemeral database and discards session annotations. The selected target remains open; the next provider query imports the original artifact again.; Default-space addresses use lowercase 0x-prefixed hexadecimal; other address spaces use <percent-encoded-space>:0x<hex>.; Windows Ghidra P0 accepts native x86, x86-64, ARMNT (Thumb-2) and ARM64 PE applications and DLLs, DOS MZ images, and explicitly selected raw 6502 images; managed, hostile, sensitive, and mutable-path targets are unsupported.; The Windows bridge uses authenticated IPv4 loopback because Node path-based IPC does not expose Java AF_UNIX sockets; the endpoint file contains no bearer token.; Windows sessions require the matching packaged Windows x64 native addon, local NTFS/ReFS targets and runtimes, and Windows 10 or later. Native handles enforce path admission, private DACLs, and Job Object ownership automatically.; Pseudocode is Ghidra decompiler output, not original source and not text-equivalent to Hopper output.; External functions and functions without an analyzable body return null; other decompiler failures remain explicit.
// pseudocode: provider-specific; not original source


/* SerialWorker::processReceivedBuffer(char*, int) */

void __thiscall SerialWorker::processReceivedBuffer(SerialWorker *this,char *param_1,int param_2)

{
  bool bVar1;
  char cVar2;
  char *pcVar3;
  string local_48 [32];
  QString local_28 [8];
  longlong local_20;
  
  std::__cxx11::string::append((string *)(this + 0x18),param_1,(longlong)param_2);
  do {
    local_20 = std::__cxx11::string::find((string *)(this + 0x18),'\n',0);
    if (local_20 == -1) {
      return;
    }
    std::__cxx11::string::substr((ulonglong)local_48,(ulonglong)(this + 0x18));
    cVar2 = std::__cxx11::string::empty(local_48);
    if (cVar2 == '\x01') {
LAB_140003db7:
      bVar1 = false;
    }
    else {
      pcVar3 = (char *)std::__cxx11::string::back(local_48);
      if (*pcVar3 != '\r') goto LAB_140003db7;
      bVar1 = true;
    }
    if (bVar1) {
      std::__cxx11::string::pop_back(local_48);
    }
    QString::fromStdString(local_28,local_48);
    lineReceived(this,local_28);
    QString::~QString(local_28);
    std::__cxx11::string::erase((string *)(this + 0x18),0,local_20 + 1);
    std::__cxx11::string::~string(local_48);
  } while( true );
}

