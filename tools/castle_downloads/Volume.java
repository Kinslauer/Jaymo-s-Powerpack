import java.io.*; import java.nio.*; import java.nio.file.*; import java.util.*; import java.util.zip.*; import java.util.stream.*;
/** One array of a whole cut build, for place.py. Usage: java Volume.java <out folder> <folder of a cut build>...  (writes <name>.i16 and <name>.json) */
public class Volume {
  static Object read(DataInputStream in, int t) throws IOException { switch(t){
    case 1: return in.readByte(); case 2: return in.readShort(); case 3: return in.readInt(); case 4: return in.readLong(); case 5: return in.readFloat(); case 6: return in.readDouble();
    case 7: {byte[] b=new byte[in.readInt()]; in.readFully(b); return b;} case 8: return in.readUTF();
    case 9: {int k=in.readByte(); int n=in.readInt(); if(k==3){int[] a=new int[n]; for(int i=0;i<n;i++)a[i]=in.readInt(); return a;} ArrayList<Object> l=new ArrayList<>(n); for(int i=0;i<n;i++) l.add(read(in,k)); return l;}
    case 10: {HashMap<String,Object> m=new HashMap<>(); for(;;){int k=in.readByte(); if(k==0) return m; String s=in.readUTF(); m.put(s,read(in,k));}}
    case 11: {int[] a=new int[in.readInt()]; for(int i=0;i<a.length;i++)a[i]=in.readInt(); return a;} case 12: {long[] a=new long[in.readInt()]; for(int i=0;i<a.length;i++)a[i]=in.readLong(); return a;} }
    throw new IOException("t"+t);}
  static Map<String,Object> load(Path p) throws IOException { try(DataInputStream in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(p)),1<<16))){ int t=in.readByte(); in.readUTF(); @SuppressWarnings("unchecked") Map<String,Object> m=(Map<String,Object>)read(in,t); return m;} }
  static int[] ints(Object o){ if(o instanceof int[] a) return a; List<?> l=(List<?>)o; int[] r=new int[l.size()]; for(int i=0;i<r.length;i++) r[i]=((Number)l.get(i)).intValue(); return r; }
  static String st(Object o){ Map<?,?> m=(Map<?,?>)o; Object n=m.get("Name"); if(n==null)n=m.get("id"); if(n==null)n=m.get("name"); Object pr=m.get("Properties"); if(pr==null)pr=m.get("properties"); String s=n.toString(); if(pr instanceof Map<?,?> q&&!q.isEmpty()) s+="["+new TreeMap<>(q).entrySet().stream().map(e->e.getKey()+"="+e.getValue()).collect(Collectors.joining(","))+"]"; return s; }
  public static void main(String[] a) throws Exception { Path out=Path.of(a[0]); Arrays.stream(a).skip(1).parallel().forEach(d->{ try{ one(out,Path.of(d)); }catch(Exception e){ System.out.println(d+" "+e); e.printStackTrace(); } }); }
  static void one(Path out, Path dir) throws Exception { String name=dir.getFileName().toString(); String js=Files.readString(dir.resolve(name+".parts.json"));
    var rx=java.util.regex.Pattern.compile("\\{[^{}]*\\}").matcher(js); List<int[]> ps=new ArrayList<>(); List<Map<String,Object>> ts=new ArrayList<>(); List<String> files=new ArrayList<>();
    int x0=9999,x1=-9999,z0=9999,z1=-9999,y0=9999,y1=-9999;
    Map<String,Path> byName=new HashMap<>(); try(Stream<Path> w=Files.walk(dir.resolve("out"))){ w.filter(p->p.toString().endsWith(".nbt")).forEach(p->byName.put(p.getFileName().toString().replace(".nbt",""),p)); }
    while(rx.find()){ String s=rx.group(); String t=val(s,"template"); t=t.substring(t.lastIndexOf('/')+1); int g=Integer.parseInt(val(s,"ground")),dx=Integer.parseInt(val(s,"dx")),dz=Integer.parseInt(val(s,"dz")); Map<String,Object> m=load(byName.get(t)); int[] sz=ints(m.get("size")); int cx=dx-sz[0]/2,cz=dz-sz[2]/2; ps.add(new int[]{cx,-g,cz}); ts.add(m); files.add(t);
      x0=Math.min(x0,cx);x1=Math.max(x1,cx+sz[0]);z0=Math.min(z0,cz);z1=Math.max(z1,cz+sz[2]);y0=Math.min(y0,-g);y1=Math.max(y1,-g+sz[1]); }
    int W=x1-x0,D=z1-z0,H=y1-y0; short[] v=new short[W*D*H]; Map<String,Integer> pal=new LinkedHashMap<>(); pal.put("none",0);
    StringBuilder ents=new StringBuilder("[");
    for(int i=0;i<ps.size();i++){ Map<String,Object> m=ts.get(i); int[] o=ps.get(i); List<?> pl=(List<?>)m.get("palette"); int[] ix=new int[pl.size()]; for(int k=0;k<ix.length;k++){ String s=st(pl.get(k)); Integer q=pal.get(s); if(q==null){q=pal.size(); pal.put(s,q);} ix[k]=q; }
      for(Object b:(List<?>)m.get("blocks")){ Map<?,?> bm=(Map<?,?>)b; int[] p=ints(bm.get("pos")); int x=p[0]+o[0]-x0,y=p[1]+o[1]-y0,z=p[2]+o[2]-z0; v[(y*D+z)*W+x]=(short)ix[((Number)bm.get("state")).intValue()]; }
      if(m.get("entities") instanceof List<?> es) for(Object e:es){ Map<?,?> em=(Map<?,?>)e; int[] p=ints(em.get("blockPos")); Object id=((Map<?,?>)em.get("nbt")).get("id"); ents.append(ents.length()>1?",":"").append("[\""+id+"\","+(p[0]+o[0])+","+(p[1]+o[1])+","+(p[2]+o[2])+"]"); } }
    ByteBuffer bb=ByteBuffer.allocate(v.length*2).order(ByteOrder.LITTLE_ENDIAN); bb.asShortBuffer().put(v); Files.write(out.resolve(name+".i16"),bb.array());
    Files.writeString(out.resolve(name+".json"),"{\"shape\":["+H+","+D+","+W+"],\"origin\":["+x0+","+y0+","+z0+"],\"palette\":["+pal.keySet().stream().map(s->"\""+s.replace("\"","'")+"\"").collect(Collectors.joining(","))+"],\"entities\":"+ents+"]}");
    System.out.println(name+" parts "+ps.size()+" x "+x0+".."+x1+" z "+z0+".."+z1+" y "+y0+".."+y1); }
  static String val(String s,String k){ var m=java.util.regex.Pattern.compile("\""+k+"\"\\s*:\\s*\"?([^\",}\\s]+)").matcher(s); m.find(); return m.group(1); }
}
