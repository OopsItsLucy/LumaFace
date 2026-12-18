using System.Reflection;
using System.Diagnostics;
using UnifiedPicoModule.Configuration;
using UnifiedPicoModule.Core;
using UnifiedPicoModule.Sdk;
using UnifiedPicoModule.Runtime;
using UnifiedPicoModule.Transport;
using Microsoft.Extensions.Logging.Abstractions;
using VRCFaceTracking.Core.Params.Data;
using VRCFaceTracking;
using U=VRCFaceTracking.Core.Params.Expressions.UnifiedExpressions;

// Isolated fixture. Explicit local forward, no broadcast.
bool udp=args[0]=="udp";
int port=int.Parse(args[1]);
var config=new ModuleConfig { Source=SourceSelection.Bridge };
config.Tongue.Enabled=false;
config.Stale.NeutralizeOnTimeout=true;
config.Bridge.IP="127.0.0.1";config.Bridge.ListenAddress="127.0.0.1";
config.Bridge.Transport=udp?BridgeTransport.Udp:BridgeTransport.Tcp;
config.Bridge.Port=port;config.Bridge.ReconnectMs=250;
using var cancel=new CancellationTokenSource();
var coordinator=new SourceCoordinator(new(){DisableEyeTracking=true,DisableFaceTracking=true},Console.WriteLine);
void Set(object o,string name,object value)=>o.GetType().GetField(name,BindingFlags.Instance|BindingFlags.NonPublic)!.SetValue(o,value);
Set(coordinator,"config",config);
ITrackingSource source=udp?
  new BridgeUdpSource(config.Bridge,Console.WriteLine,true,true,0,port):
  new BridgeTcpSource(config.Bridge,Console.WriteLine,true,true,port);
var sources=(List<ITrackingSource>)typeof(SourceCoordinator).GetField("sources",BindingFlags.Instance|BindingFlags.NonPublic)!.GetValue(coordinator)!;
sources.Add(source);
UnifiedTracking.Data=new UnifiedTrackingData();
var mod=new UnifiedPicoTrackingModule{Logger=NullLogger.Instance,ModuleInformation=new(){Active=true}};
Set(mod,"coordinator",coordinator);
Set(mod,"ownsFace",true);Set(mod,"ownsEye",true);
Set(mod,"pipeline",new TrackingPipeline(config)); Set(mod,"config",config);
Set(mod,"diagnostics",new DiagnosticReporter(Console.WriteLine)); Set(mod,"stopped",false);
mod.Status=VRCFaceTracking.Core.Library.ModuleState.Active;
source.Start(cancel.Token);
var timer=Stopwatch.StartNew();
float Weight(U u)=>UnifiedTracking.Data.Shapes[(int)u].Weight;
ulong last=0;long eye=0,native=0;
float left=0,right=0,maxJaw=0,pupil=0;
int seen=0,matches=0;
var lastData=0L;
try {
  while(timer.Elapsed.TotalSeconds<21){
    mod.Update();
    var snap=source.Snapshot;
    eye=Math.Max(eye,snap.EyeSequence);native=Math.Max(native,snap.MouthSequence);
    if(snap.DeviceMouth?.View?.Mouth !=null && snap.DeviceMouth.Sensor!=last){
        seen++;
        last=snap.DeviceMouth.Sensor;lastData=timer.ElapsedMilliseconds;
        left=Math.Max(left,Weight(U.TongueLeft));right=Math.Max(right,Weight(U.TongueRight));
        maxJaw=Math.Max(maxJaw,Weight(U.JawOpen));pupil=Math.Max(pupil,UnifiedTracking.Data.Eye.Left.PupilDiameter_MM);
        if(Weight(U.JawOpen)>.6f && Math.Abs(UnifiedTracking.Data.Eye.Left.PupilDiameter_MM-4.35f)<.01f)matches++;
    }
    if(lastData>0 && timer.ElapsedMilliseconds-lastData>550)break;
  }
  Console.WriteLine($"{args[0]} LFM1 distinct snapshots={seen}, E={eye}, X mouth={native}, max left={left}, right={right}, pupil={pupil}, jaw={maxJaw}, joint={matches}");
  if(seen<350 || eye<500 || native<500 || left<.6 || right<.6 || matches<300 || Weight(U.TongueLeft)!=0 || Weight(U.TongueRight)!=0) return 1;
  return 0;
} finally {cancel.Cancel();mod.Teardown();}
