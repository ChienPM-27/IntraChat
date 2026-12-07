package vn.intrachat.auth;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import vn.intrachat.protocol.FrameCodec;
import java.io.*;
public final class AuthProtocol {
    public static final ObjectMapper JSON=new ObjectMapper();
    public static ObjectNode message(String type){return JSON.createObjectNode().put("type",type);}
    public static ObjectNode ok(){return JSON.createObjectNode().put("success",true);}
    public static ObjectNode error(String code){return JSON.createObjectNode().put("success",false).put("code",code);}
    public static JsonNode read(InputStream in)throws IOException{return JSON.readTree(FrameCodec.readFrame(in,FrameCodec.CONTROL_LIMIT));}
    public static void write(OutputStream out,JsonNode node)throws IOException{FrameCodec.writeFrame(out,JSON.writeValueAsBytes(node),FrameCodec.CONTROL_LIMIT);}
    private AuthProtocol(){}
}
