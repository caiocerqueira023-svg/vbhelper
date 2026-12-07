// rea decompile_all
// name: main
// address: 0x1400016e0
// body: available
// range: 0x1400016e0-0x140001a20 inclusive
// range: 0x140001a9f-0x140001ab2 inclusive
// non_contiguous: true
// provider: Ghidra 12.1.4 (ghidra)
// analysis_profile: 9243810d1cfdf8e0943d40cca798804e568fe6a54e11415ffbc5ac67c76b80c0
// limitations: The session serves operations only after Ghidra reports default auto-analysis complete; incomplete analysis does not expose partial results.; Ghidra Program checkpoint mode is disabled: closing discards metadata edits; original executable bytes are unchanged. For stock ELF/PE/Mach-O on Linux/macOS, set REA_GHIDRA_CHECKPOINT_DIR to a private absolute directory before starting REA (restart MCP after changing its startup environment).; Cancelling an active Ghidra request terminates its ephemeral database and discards session annotations. The selected target remains open; the next provider query imports the original artifact again.; Default-space addresses use lowercase 0x-prefixed hexadecimal; other address spaces use <percent-encoded-space>:0x<hex>.; Windows Ghidra P0 accepts native x86, x86-64, ARMNT (Thumb-2) and ARM64 PE applications and DLLs, DOS MZ images, and explicitly selected raw 6502 images; managed, hostile, sensitive, and mutable-path targets are unsupported.; The Windows bridge uses authenticated IPv4 loopback because Node path-based IPC does not expose Java AF_UNIX sockets; the endpoint file contains no bearer token.; Windows sessions require the matching packaged Windows x64 native addon, local NTFS/ReFS targets and runtimes, and Windows 10 or later. Native handles enforce path admission, private DACLs, and Job Object ownership automatically.; Pseudocode is Ghidra decompiler output, not original source and not text-equivalent to Hopper output.; External functions and functions without an analyzable body return null; other decompiler failures remain explicit.
// pseudocode: provider-specific; not original source


/* WARNING: Removing unreachable block (ram,0x00014000178c) */

int __cdecl main(int _Argc,char **_Argv,char **_Env)

{
  int iVar1;
  SerialWorker *this;
  int local_res8 [2];
  char **local_res10;
  code *pcVar2;
  undefined8 uVar3;
  code *pcVar4;
  undefined8 uVar5;
  code *local_1d8;
  undefined8 uStack_1d0;
  code *local_1c8;
  undefined8 uStack_1c0;
  SerialDropdownWindow local_1b8 [64];
  SerialWindow local_178 [160];
  QThread local_d8 [16];
  serialib local_c8 [48];
  QApplication local_98 [24];
  QObject local_80 [8];
  QObject local_78 [8];
  QObject local_70 [8];
  code *local_68;
  undefined8 local_60;
  int local_54;
  SerialWorker *local_50;
  
  local_res8[0] = _Argc;
  local_res10 = _Argv;
  __main();
  QApplication::QApplication(local_98,local_res8,local_res10,0x50f13);
  serialib::serialib(local_c8);
  QThread::QThread(local_d8,(QObject *)0x0);
  this = operator_new(0x38);
  SerialWorker::SerialWorker(this,(QObject *)0x0,local_c8);
  local_50 = this;
  QObject::moveToThread((QObject *)this,local_d8);
  pcVar2 = SerialWorker::start;
  uVar3 = 0;
  pcVar4 = QThread::started;
  uVar5 = 0;
  local_1c8 = QThread::started;
  uStack_1c0 = 0;
  local_1d8 = SerialWorker::start;
  uStack_1d0 = 0;
  QObject::connect<void(QThread::*)(QThread::QPrivateSignal),void(SerialWorker::*)()>
            (local_80,local_d8,&local_1c8,local_50,&local_1d8,0);
  QMetaObject::Connection::~Connection((Connection *)local_80);
  local_1c8 = QThread::finished;
  uStack_1c0 = 0;
  local_1d8 = QObject::deleteLater;
  uStack_1d0 = 0;
  QObject::connect<void(QThread::*)(QThread::QPrivateSignal),void(QObject::*)()>
            (local_78,local_d8,&local_1c8,local_50,&local_1d8,0,pcVar2,uVar3,pcVar4,uVar5);
  QMetaObject::Connection::~Connection((Connection *)local_78);
  SerialWindow::SerialWindow(local_178,(QWidget *)0x0,local_c8);
  QWidget::show((QWidget *)local_178);
  local_1c8 = SerialWorker::lineReceived;
  uStack_1c0 = 0;
  local_1d8 = SerialWindow::appendSerialLine;
  uStack_1d0 = 0;
  QObject::connect<void(SerialWorker::*)(QString_const&),void(SerialWindow::*)(QString_const&)>
            (local_70,local_50,&local_1c8,local_178,&local_1d8,2);
  QMetaObject::Connection::~Connection((Connection *)local_70);
  SerialDropdownWindow::SerialDropdownWindow(local_1b8,(QWidget *)local_178,local_c8);
  QWidget::show((QWidget *)local_1b8);
  QThread::start(local_d8,7);
  local_54 = QApplication::exec();
  QThread::requestInterruption(local_d8);
  QThread::quit(local_d8);
  QDeadlineTimer::QDeadlineTimer((QDeadlineTimer *)&local_68,0,1);
  local_1c8 = local_68;
  uStack_1c0 = local_60;
  QThread::wait(local_d8,&local_1c8);
  iVar1 = local_54;
  SerialDropdownWindow::~SerialDropdownWindow(local_1b8);
  SerialWindow::~SerialWindow(local_178);
  QThread::~QThread(local_d8);
  serialib::~serialib(local_c8);
  QApplication::~QApplication(local_98);
  return iVar1;
}

