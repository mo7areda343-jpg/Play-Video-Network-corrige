placeholdersb.append("Title: ")
  .append(titleView != null ? titleView.getText() : "")
  .append("\n");
sb.append("Time: ")
  .append(timeView != null ? timeView.getText() : "")
  .append("\n");
sb.append("Speed: ")
  .append(speedView != null ? speedView.getText() : "")
  .append("\n");
sb.append("Decoder: ")
  .append(decoderInfo != null ? decoderInfo : "")
  .append("\n");
sb.append("List items: ")
  .append(listItemsCount)
  .append("\n");
